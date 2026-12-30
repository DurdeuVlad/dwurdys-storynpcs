"""Read the three matching releases. Never read untagged gameplay files."""
import json
import re
import subprocess
from io import BytesIO
from pathlib import Path

import yaml
from PIL import Image

JAVA = "src/main/java/com/storynpcs/"
ASSET = "src/main/resources/assets/storynpcs/"
DATA = "src/main/resources/data/storynpcs/"
VILLAGE = DATA + "zones/starter_village/definitions/"
ICONS = dict(services="mailbox_front", spawns="npc_cloner",
             boards="quest_board", factions="ranking_board", events="redstone_block_on",
             start="npc_wand", journal="nbt_book", quests="quest_board",
             village="builder_block", trade="mailbox_front", combat="ranking_board",
             npc="npc_wand", talk="npc_dialogue_wand", author="quest_board",
             tools="npc_cloner", jobs="carpentry_bench_front", world="npc_path",
             zones="region_wand", scripts="scripted_block", install="npc_teleporter",
             packs="copy_block", commands="redstone_block", rights="border",
             settings="builder_block", client="npc_mounter", faq="npc_soulstone",
             coins="coin", smith="carpentry_bench_front", auctions="coin_pouch", dungeons="scripted_door",
             routines="npc_path", checks="nbt_book", sites="border", lite="npc_wand", paper="npc_dialogue_wand", history="nbt_book")


def encode(im, fmt="PNG"):
    buf = BytesIO()
    im.save(buf, fmt, quality=86, optimize=True)
    return buf.getvalue()


def table(head, rows):
    if not rows:
        raise ValueError(f"No data for {head}")
    def cells(row):
        return " | ".join(f'<span class="field">{label} </span>{value}' if i and value else str(value)
                          for i,(label,value) in enumerate(zip(head,row,strict=True)))
    return "\n".join([" | ".join(head), " | ".join(["---"] * len(head)), *map(cells, rows)])


def clean(s):
    return re.sub("[\u2014\u2015]", ", ", s)


def custom_name(item):
    return json.loads(json.loads(item["itemData"])["minecraft:custom_name"])


def reward(r):
    if r["type"] == "FACTION_POINTS":
        return "faction points ("+r["target"]+")"
    label = r.get("target",r["type"]).replace("minecraft:","").replace("_"," ")
    return label + (" ("+custom_name(r)+")" if "itemData" in r else "")


# The commit of the newest StoryNPCs Lite that is public on CurseForge. The plugin has no tags of its own.
# Its version number is not that of the mod: change this when a new Lite is uploaded.
LITE = "c8ff7cddc8d0863da58efe32db5d4a12a8a37f8c"


class Wiki:
    def __init__(self, root):
        self.root = root.parent
        tags = self.git("tag", "--sort=-version:refname").decode().splitlines()
        self.ref = next(t for t in tags if re.fullmatch(r"v\d+\.\d+\.\d+", t))
        self.version = self.ref[1:]
        self.paper = self.ref + "-mc26.1.2"
        self.paths = self.git("ls-tree", "-r", "--name-only", self.ref).decode().splitlines()
        self.lang = json.loads(self.read(ASSET + "lang/en_us.json"))
        self.lite_build = self.read("lite/build.gradle", LITE)
        self.lite = re.search(r"(?m)^version = '([^']+)'", self.lite_build)[1]
        self.keys = dict(re.findall(r'key\("(\w+)", GLFW.GLFW_KEY_(\w+)', self.java("client/StoryNpcsKeys")))
        self.journal = self.keys["quest_log"]
        greeting = self.yaml(DATA + "definitions/dialogues/captain_dialogue.yaml")["nodes"]["greeting"]
        self.line = greeting["text"]
        self.reply = greeting["options"][0]["text"]
        self.config = self.read("docs/CONFIGURATION.md")
        self.registry = self.java("command/StoryNpcsCommands")

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root)

    def read(self, path, tag=None):
        return self.git("show", (tag or self.ref) + ":" + path).decode("utf-8-sig")

    def java(self, path):
        return self.read(JAVA + path + ".java")

    def yaml(self, path):
        return yaml.safe_load(self.read(path))

    def nav_icon(self, url):
        return "items/" + ICONS[url.strip("/")] + ".png"

    def nav(self, name):
        return []

    def pages(self):
        return {}

    def files(self):
        out = {}
        for path in self.paths:
            if path.startswith((ASSET+"textures/item/", ASSET+"textures/block/")) and path.endswith(".png"):
                out["items/"+Path(path).name] = self.git("show", self.ref+":"+path)
        out["logo.png"] = out["items/npc_dialogue_wand.png"]
        for name in ("captain", "merchant", "mercenary", "goblin"):
            im = Image.open(BytesIO(self.git("show", self.ref+":"+ASSET+"textures/entity/"+name+".png"))).convert("RGBA")
            u = im.width // 64
            head = im.crop((8*u, 8*u, 16*u, 16*u))
            head.alpha_composite(im.crop((40*u, 8*u, 48*u, 16*u)))
            out[name+".png"] = encode(head)
        folder = "docs/promo/gallery/"
        for shot in json.loads(self.read(folder+"gallery.json")):
            n = shot["file"][:2]
            if n in ("03", "06", "20"):
                continue
            im = Image.open(BytesIO(self.git("show", self.ref+":"+folder+shot["file"])))
            im.thumbnail((1800 if n == "01" else 1280, 1080))
            out["shots/"+n+".jpg"] = encode(im.convert("RGB"), "JPEG")
        return out

    def m_picture(self, link, name, caption, alt):
        """A picture made in Blender, from docs/pictures. Never call it a screenshot."""
        src = link(f"pictures/{name}.webp")
        return (f'<figure class="shot"><img src="{src}" width="1280" height="720" loading="lazy" '
                f'alt="{alt}"><figcaption>{caption}</figcaption></figure>')

    def m_keys(self, link):
        return table(["Control", "Default key"], [
            (self.lang["key.storynpcs."+k], "Unbound" if v == "UNKNOWN" else "`"+v+"`")
            for k, v in self.keys.items()])

    def m_lite(self, link):
        plugin = yaml.safe_load(self.read("lite/src/main/resources/paper-plugin.yml", LITE))
        java = re.search(r"LanguageVersion.of\((\d+)", self.lite_build)[1]
        return f"**StoryNPCs Lite {self.lite}** runs on Paper **{plugin['api-version']}** with Java **{java}**."

    def m_ref(self, link):
        return self.ref

    def m_lite_version(self, link):
        return self.lite

    def m_lite_ref(self, link):
        return LITE

    def m_lite_shot(self, link, name, caption, alt):
        """A real screenshot of the plugin, from docs/lite-shots."""
        src = link(f"lite-shots/{name}.jpg")
        return (f'<figure class="shot"><img src="{src}" width="1280" height="720" loading="lazy" '
                f'alt="{alt}"><figcaption>{caption}</figcaption></figure>')

    def m_shot(self, link, name, caption, alt, height=720):
        """A real screenshot of the mod, from docs/game."""
        src = link(f"game/{name}.jpg")
        return (f'<figure class="shot"><img src="{src}" width="1280" height="{height}" loading="lazy" '
                f'alt="{alt}"><figcaption>{caption}</figcaption></figure>')

    def m_versions(self, link):
        rows = []
        for tag in (self.ref+"-mc1.20.1", self.ref, self.paper):
            p = dict(re.findall(r"(?m)^(\w+)=(.*)", self.read("gradle.properties", tag)))
            java = re.search(r"LanguageVersion.of\((\d+)", self.read("build.gradle", tag))[1]
            loader = "NeoForge "+p["neo_version"] if "neo_version" in p else "Forge "+p["forge_version"]+" / NeoForge"
            rows.append((p["minecraft_version"], loader, java))
        return table(["Minecraft", "Made with", "Java"], rows)

    def m_mods(self, link):
        rows = []
        for tag in (self.ref+"-mc1.20.1", self.ref):
            src = self.read(JAVA+"integration/OutsideMod.java", tag)
            for name, ver in re.findall(r'\w+\("\w+", "([^"]+)", "([0-9][^"]*)"', src):
                rows.append((tag, name, ver))
        return table(["Release", "Mod", "Version"], rows)

    def m_quests(self, link, town=False):
        folder = (VILLAGE if town else DATA+"definitions/")+"quests/"
        out = []
        for path in self.paths:
            if not path.startswith(folder) or not path.endswith(".yaml"):
                continue
            q = self.yaml(path)
            portrait = ""
            if not town:
                face = {"storynpcs:guard_captain":"captain","storynpcs:merchant":"merchant"}[q["objectives"][-1]["target"]]
                portrait = f"![{face}]({face}.png) "
            out.extend(["## "+q["title"], portrait+q["description"]])
            if q.get("prerequisites"):
                out.append("Finish first • "+", ".join(q["prerequisites"]))
            for o in q["objectives"]:
                desc = o.get("description", "Defeat goblin raiders" if o["type"] == "KILL_ENTITY" else o["type"].replace("_"," ").title())
                if "itemData" in o:
                    desc += " • " + custom_name(o)
                out.append(f"- {desc} ({o.get('requiredCount',1)} × `{o.get('target','')}`)" +
                           (" • handed in" if o.get("consume") else ""))
            rewards = [str(r.get("amount",1))+" × "+reward(r)
                       for r in q["rewards"]]
            out.extend(["**Rewards** • "+", ".join(rewards), "`"+q["id"]+"` • "+q["repeatType"].lower()])
        return clean("\n\n".join(out))

    def m_trade(self, link):
        data = DATA+"definitions/npcs/"
        shop = self.yaml(data+"merchant.yaml")["trader"]
        hire = self.yaml(data+"mercenary.yaml")["companion"]
        return table(["Offer", "Emeralds", "Use limit"], [
            (str(a.get("offerCount",1))+" × "+a["offerItemId"].split(":")[1].replace("_"," "),
             a["priceCount"], a.get("maxUses","No limit set")) for a in shop["listings"]]) + (
            f"\n\n## Hire Kestrel\n\nPay {hire['wageAmount']} emeralds on hiring and every "
            f"{hire['wageIntervalTicks']:,} ticks after that. If you cannot pay, the service pauses.")

    def m_tools(self, link):
        hints = dict(re.findall(r"^\| \[([^\]]+)\]\(.*?\) \| (.*?) \|", self.read("docs/creator/BLOCKS.md"), re.M))
        out = []
        for kind in ("item","block"):
            out.append("## "+("Creator tools" if kind=="item" else "Blocks"))
            for k, v in self.lang.items():
                if not k.startswith(kind+".storynpcs.") or k.count(".")!=2:
                    continue
                name = k.split(".")[-1]
                tex = {"board_part":"board_panel","mailbox":"mailbox_front","carpentry_bench":"carpentry_bench_front"}.get(name,name)
                hint = " ".join(s for key,s in self.lang.items() if key.startswith(k+".tooltip."))
                if kind == "block":
                    hint = hints.get(v, "") if name != "board_part" else "Part of a larger board."
                if name == "npc_wand":
                    hint = hint.replace("Sneak + right-click", "Right-click")
                out.append(f'![{v}](items/{tex}.png) **{v}** `storynpcs:{name}`  \n{hint}')
        return clean("\n\n".join(out))

    def m_jobs(self, link):
        jobs = re.sub(r"/\*.*?\*/","",self.java("domain/job/JobType"),flags=re.S)
        return ", ".join(x.replace("_"," ").title() for x in re.findall(r"(?m)^    ([A-Z_]+)",jobs))

    def m_buildings(self, link):
        return ", ".join(Path(p).stem.replace("_"," ").title() for p in self.paths
                         if p.startswith(DATA+"schematics/") and p.endswith(".schematic"))

    def m_hub(self, link):
        return clean("\n\n".join("### "+k.split(".")[-1].title()+"\n\n"+v for k,v in self.lang.items()
                                if k.startswith("gui.storynpcs.world.help.")))


    def m_settings(self, link):
        src = self.java("config/ServerSettings")
        defs = dict(re.findall(r' = (?:toggle|whole|choice|ids|zone|word)\("([^"]+)",\s*([^,\n]+)', src))
        constants = dict(re.findall(r'final (?:int|String) (\w+) = ([^;]+);', src))
        constants["FileHistory.KEEP"] = re.search(r'KEEP = (\d+)', self.java("history/FileHistory"))[1]
        rows = {}
        # The release table supplies human descriptions and expanded simulation budgets.
        for line in self.config.split("## All settings")[1].splitlines():
            if not line.startswith("| `"):
                continue
            name, default, limits, desc = [s.strip() for s in line.strip("|").split("|",3)]
            k = name.strip("`")
            if k in defs and f'ids("{k}"' not in src:
                value = constants.get(defs[k], defs[k]).strip('"').split(".")[-1]
                default = "`"+re.sub(r"(?<=\d)_(?=\d)", "", value)+"`"
            rows.setdefault(k.split(".")[0], []).append((name,default,limits,desc))
        missing = defs.keys() - {r[0].strip("`") for group in rows.values() for r in group}
        if missing:
            raise ValueError(missing)
        return clean("\n\n".join("## "+group+"\n\n"+table(["Setting","Default","Allowed","Effect"], entries)
                                 for group,entries in rows.items()))

    def m_client(self, link):
        src = self.java("client/StoryNpcsClientConfig")
        out = []
        for name, body in re.findall(r'\.push\("(\w+)"\);(.*?)b.pop', src, re.S):
            rows = []
            for desc, key, args in re.findall(r'b.comment\((.*?)\)\s*\.translation.*?\.define\w*\("(\w+)", (.*?)\);', body, re.S):
                default, *limits = args.split(", ")
                value = default.split(".")[-1]
                if limits:
                    value += " ("+" to ".join(limits)+")"
                rows.append(("`"+key+"`",value," ".join(re.findall(r'"([^"]+)"',desc))))
            out.append("## "+name+"\n\n"+table(["Key","Default (range)","Effect"],rows))
        return "\n\n".join(out)

    def m_rights(self, link):
        rights = re.findall(r'^    [A-Z_]+\("(\w+)"\)',self.java("permission/Right"),re.M)
        notes = dict(re.findall(r'^\| `storynpcs\.(\w+)` \| (.*) \|',self.config,re.M))
        return table(["Permission","Access"], [("`storynpcs."+k+"`",notes[k]) for k in rights])

    def m_commands(self, link):
        # Split the root chain, then resolve builders defined in other methods or classes.
        src = self.registry
        rows = []
        for part in src.split("dispatcher.register(root)")[0].split("\n                .then(")[1:]:
            external = re.match(r'(?:com.storynpcs.zone.)?(\w+)\.(\w+)\(',part)
            external = external if external and external[1] != "Commands" else None
            if external:
                cls = external[1]
                path = ("zone/" if cls=="ZoneCommands" else "command/")+cls
                part = re.split(r"> "+external[2]+r"\(", self.java(path), maxsplit=1)[1].split("return Commands.literal(",1)[1]
                part = "Commands.literal("+part.split("\n    }")[0]
            elif not part.startswith("Commands.literal"):
                method = part.split("(")[0]
                part = src.split(" "+method+"() {",1)[1].split("\n    }")[0]
            if external and cls == "RankingCommands":
                part += self.java(path).split("return Commands.literal")[0].split("var show = ")[1]
            if external:
                part = part.replace(".then(literal(", ".then(Commands.literal(")
            for method in re.findall(r"\.then\((npc\w+Commands)\(\)", part):
                part += src.split(" "+method+"() {")[1].split("\n    }")[0]
            if "LessonCommands.create(" in part:
                part += self.java("command/LessonCommands")
            names = re.findall(r'Commands.literal\("([^"]+)"',part)
            name = names[0]
            if name in ("party","team"):
                names.extend(re.findall(r'party\w+\("(\w+)"',part))
                names.append("invite")
            gate = re.search(r'requires\(Right\.(\w+)::has',part.split(".then(")[0])
            right = gate[1].lower() if gate else "See help"
            helper = re.search(r'orHelper\(Right\.(\w+)\)',part.split(".then(")[0])
            if helper:
                right = helper[1].lower()+" or players"
            if "requires(Right::hasAny)" in part.split(".then(")[0]:
                right = "Any creator right"
            rows.append(("`/storynpcs "+name+"`",right,
                         ", ".join(dict.fromkeys(names[1:])) or ""))
        return table(["Command", "Permission", "Words it knows"], sorted(rows))


    def m_values(self, link, path, enum=""):
        src = re.sub(r"/\*.*?\*/|//[^\n]*","",self.java(path),flags=re.S)
        if enum:
            src = src.split("enum "+enum+" {")[1].split("}")[0]
        names = re.findall(r"(?m)^\s*([A-Z][A-Z_]+)\s*(?=[,;(]|$)",src)
        if not names:
            raise ValueError(path)
        return ", ".join("`"+n+"`" for n in names)

    def m_moves(self, link):
        moves = re.findall(r'make\("([^"]+)", "([^"]+)", Playback.(\w+)', self.java("domain/animation/ReadyAnimations"))
        return table(["Animation","ID","Playback"],[(label,"`storynpcs:"+key+"`",mode.lower()) for key,label,mode in moves])

    def m_skins(self, link):
        src = self.read("lite/mod-sources.gradle", LITE)
        rows = re.findall(r'(?:toggle|text)\("(skins\.\w+)", (.*?)"([^"]+)"\);',src)
        return table(["Lite setting","Default","Effect"],[("`"+k+"`",v.strip(", ") or "Empty",d) for k,v,d in rows])

    def m_example(self, link, name):
        return "```yaml\n"+self.read(DATA+"definitions/"+name+".yaml").strip()+"\n```"

    def m_abilities(self, link):
        src = self.java("domain/ability/AbilityType")
        triggers = self.java("domain/ability/AbilityTrigger")
        rows = []
        for ability, allowed in re.findall(r"^    (\w+)\(EnumSet\.(.*)",src,re.M):
            options = (re.findall(r"^    ([A-Z_]+)", triggers,re.M) if "allOf" in allowed
                       else re.findall(r"AbilityTrigger\.([A-Z_]+)", allowed))
            rows.append((ability,", ".join(options)))
        return table(["Ability","Triggers"],rows)

    def m_paper_tools(self, link):
        src = self.read("lite/"+JAVA+"lite/Tool.java", LITE)
        pairs = re.findall(r'"(\w+)", Items\.(\w+)', src)
        names = json.loads(self.read(ASSET+"lang/en_us.json", LITE))
        return table(["Tool","Looks like"], [(names.get("item.storynpcs."+k) or names["block.storynpcs."+k],v.replace("_"," ").title()) for k,v in pairs])
