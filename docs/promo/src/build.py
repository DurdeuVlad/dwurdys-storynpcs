import sys, os; sys.path[:0]=['/tmp/promo/lib','/tmp/promo/storynpcs']
from render import *; from brand import BRAND
R='/tmp/storynpcs-cap/raw/'
S='/tmp/promo/storynpcs/shots/'
F=lambda *a,**k: feature_card(BRAND,*a,**k)
HERO=R+'sn_01_hero.png'
BIG=" .bt{font-size:44px} .bd{font-size:30px;margin-top:14px}"
def boxes(items,cols=2,rows=2):
    b="".join(f'<div class="box"><div class="bt">{a}</div><div class="bd">{c}</div></div>' for a,c in items)
    return f'<div class="grid" style="grid-template-columns:repeat({cols},1fr);grid-template-rows:repeat({rows},1fr)">{b}</div>'

Y=lambda t: t.replace('&','&amp;').replace('<','&lt;')
yaml_npc='''id: "storynpcs:tomas_farmer"
dialogueId: "storynpcs:tomas_dialogue"
display:
  name: "Old Tomas"
  title: "Wheat Farmer"
marks:
  - { type: 1, color: 16776960, text: "!" }'''
yaml_dlg='''offer:
  text: "Bring me twelve bundles of wheat
         and Elsie will bake for the watch."
  options:
    - text: "Consider it done."
      targetNodeId: "accepted"
      actions:
        - type: "START_QUEST"
          target: "storynpcs:bread_for_garrison"
    - text: "Maybe later."
      targetNodeId: "bye"'''
code=lambda t,f: f'<div class="box"><div class="bt">{f}</div><pre class="mono" style="font-size:25px;line-height:1.38;color:#e6dcff;margin-top:16px;white-space:pre">{Y(t)}</pre></div>'
yaml=info_card(BRAND,"Plain text you can version","Everything is a YAML file",
  f'<div class="grid" style="grid-template-columns:1fr 1.25fr">{code(yaml_npc,"npcs/tomas_farmer.yaml")}{code(yaml_dlg,"dialogues/tomas_dialogue.yaml")}</div>',
  " .inner{bottom:250px} .note{position:absolute;left:96px;right:96px;bottom:140px;font-size:30px;color:var(--muted)}")
yaml=(yaml[0].replace('</body>','<div class="note">Edit files while the server runs, then <span class="mono" style="color:var(--fg)">/storynpcs reload</span>. Every in-game editor writes the same files.</div></body>'),)+yaml[1:]

roles=info_card(BRAND,"More than talking heads","Give NPCs a job",
  boxes([("Trader","Fixed listings with stock limits per item. Players pay with any item you choose."),
         ("Banker","A private vault for each player, with extra tabs they buy for a price you set."),
         ("Bard, healer, transporter","Buff nearby players, heal allies, or carry players to travel points they have unlocked."),
         ("11 job types","Guard, farmer, builder, follower, spawner, item giver and more, set in the NPC's YAML.")]),BIG)

pack=info_card(BRAND,"For modpack and server makers","Ship a story with your pack",
  boxes([("Lives in the world folder","world/storynpcs/definitions holds every NPC, dialogue, quest and faction. Copy it into any world."),
         ("Errors name the file","/storynpcs reload validates everything first: missing dialogues, dangling options, unreachable nodes."),
         ("Import CustomNPCs clones","/storynpcs import reads CustomNPCs clone exports as a dry run first, then applies with rollback."),
         ("Hooks for other mods","NeoForge events for quests, dialogue and NPCs, plus a typed Java API and bounded scripts.")]),BIG)

cards=[
 ('01-title',title_card(BRAND,HERO)),
 ('02-npcs',F(R+'sn_01_hero.png',"Named NPCs, not villagers","Each NPC has its own skin, name, title and a quest mark over its head that shows when it has something for you.",zoom=1.9,focus="42% 78%")),
 ('22-village',F(R+'sn_22_village_wide.png',"A whole town of characters","Guards, traders, a banker, a farmer, a baker and a chronicler, each with a name, a job and something to say.",zoom=1.5,focus="52% 62%")),
 ('03-dialogue',F(S+'sn_02_dialogue.png',"Branching dialogue","Every option leads to another node. Options can be gated by conditions and can run actions when picked.")),
 ('04-quest-offer',F(S+'sn_03_dialogue_choice.png',"Quests start in conversation","An option tagged [Quest: ...] starts that quest when the player picks it.")),
 ('05-graph',F(S+'sn_04_graph_editor.png',"See the whole conversation","The in-game graph editor shows every node and link. Add nodes, link options, validate, undo and save back to YAML.",focus="50% 0%")),
 ('06-yaml',yaml),
 ('07-quest-editor',F(S+'sn_06_quest_editor.png',"Quests with objectives and rewards","Kill, collect, visit or talk-to objectives. Rewards in XP, items, faction points or commands. One-time, daily or weekly.")),
 ('08-factions',F(S+'factions_pair.png',"Factions remember you","Each player has a standing with every faction. Below the hostile line, that faction's NPCs attack on sight. Set the lines per faction.")),
 ('10-trade',F(S+'sn_09_trade.png',"Traders with limited stock","Each listing costs one or two items. Limited listings count down as players buy, so stock can run out.")),
 ('11-bank',F(S+'sn_10_bank.png',"A vault at the banker","Players deposit and withdraw items at a banker NPC. Extra vault tabs cost what you set, here 16 emeralds.")),
 ('12-npc-editor',F(S+'sn_11_npc_editor.png',"Edit an NPC in game","Sneak and right-click with the NPC Wand: name, title, skin, health, damage, movement, stance and dialogue in one screen.")),
 ('14-rules',F(S+'sn_13b_rules_form.png',"Behaviour rules without code","When damaged, on interact, at low health, on a timer: pick a trigger, a condition and an action.")),
 ('15-hub',F(S+'sn_14_hub.png',"One hub for every tool","The Authoring Hub lists 17 panels, from identity and display to jobs, quests and factions, with the command for each.")),
 ('16-mail',F(S+'sn_15c_mail_read.png',"NPC mail","Quests and NPCs can send players letters. Players read, delete and write their own from the mailbox.")),
 ('17-tools',F(R+'sn_16_tools.png',"Nine creator tools","Wand, cloner, path tool, mounter, dialogue wand, teleporter, remover, soulstone and NBT book, in their own creative tab.",zoom=1.5,focus="50% 50%")),
 ('18-reload',F(S+'sn_17b_reload_fixed.png',"Change it live","Edit YAML while the server runs. /storynpcs reload checks every file first and only swaps in content that passes.",focus="50% 100%")),
 ('19-roles',roles),
 ('20-pack',pack),
]
O2='/tmp/promo/storynpcs/gallery/'
only=sys.argv[1:]
J=[(*c,O2+f'gallery-{k}.png') for k,c in cards if not only or k in only]
if not only:
    B2=dict(BRAND,tagline='NPCs with names, branching dialogue, quests, factions and jobs. Built in game or in YAML.',chips=["NeoForge 1.21.1","Forge 1.20.1","NeoForge 26.1.2","Client + server"])
    J.append((*header_banner(B2,HERO),O2+'banner.png'))
render_all(J)
