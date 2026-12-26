// Lets scripts that were written for CustomNPCs run in StoryNPCs. Written from the
// names that such scripts call; everything is done with what every StoryNPCs script
// can do, see docs/creator/SCRIPTING.md. ScriptHost runs this file once for each
// script with "dialect: customnpcs", and the script itself once for each NPC or block.
//
// CnpcScripts finds the names in this file to tell an importing player which calls
// of a script are not here, so write each function as "name: function".
(function (shared) {
  'use strict';

  var EFFECTS = ['', 'speed', 'slowness', 'haste', 'mining_fatigue', 'strength', 'instant_health', 'instant_damage',
    'jump_boost', 'nausea', 'regeneration', 'resistance', 'fire_resistance', 'water_breathing', 'invisibility',
    'blindness', 'night_vision', 'hunger', 'weakness', 'poison', 'wither', 'health_boost', 'absorption',
    'saturation', 'glowing', 'levitation', 'luck', 'unluck', 'slow_falling', 'conduit_power', 'dolphins_grace',
    'bad_omen', 'hero_of_the_village'];
  var ANIMATIONS = {3: 'hug', 5: 'dance', 6: 'aim', 7: 'crawl', 8: 'point', 10: 'wave', 11: 'bow', 12: 'no', 13: 'yes'};
  /** The time of day, also from a world that has no day of its own. */
  var CLOCK = 'time of minecraft:overworld ';
  var GAME_MODES = ['survival', 'creative', 'adventure', 'spectator'];

  function run(command) { return storynpcs.runCommand(command); }

  /** A command of the script itself. Scenes are the one thing whose command has another name here. */
  function theirCommand(command) {
    run(String(command).replace(/^\/?noppes\s+scene\s+(start|reset|stop)\s+(\S+)/, function (all, what, scene) {
      return 'storynpcs scene ' + (what == 'start' ? 'start' : 'cancel') + ' cnpc:scene_'
        + scene.toLowerCase().replace(/[^a-z0-9_.-]+/g, '_').replace(/^[_.]+|[_.]+$/g, '');
    }));
    return storynpcs.commandOutput();
  }

  /** What "data get" answers about somebody, or null. */
  function read(who, path) {
    run('data get entity ' + who + ' ' + path);
    var answer = storynpcs.commandOutput();
    var at = answer.indexOf(': ');
    return at < 0 ? null : answer.substring(at + 2);
  }

  function number(who, path) {
    var text = read(who, path);
    return text == null ? 0 : parseFloat(text);
  }

  function json(text) { return JSON.stringify({text: String(text)}); }

  /** The id that the import gives to dialog 12, quest 3 and so on; other ids stay as they are. */
  function id(kind, value) {
    return /^\d+(\.0)?$/.test(String(value)) ? 'cnpc:' + kind + '_' + parseInt(value, 10) : String(value);
  }

  function idNumber(name) {
    var end = /_(\d+)$/.exec(String(name));
    return end ? parseInt(end[1], 10) : -1;
  }

  /**
   * A kind of object. In CustomNPCs e.npc.getName() and e.npc.name are the same,
   * so every get, is and set function can also be used as a value.
   */
  function kind(parent, functions) {
    var made = Object.create(parent);
    Object.keys(functions).forEach(function (name) { made[name] = functions[name]; });
    Object.keys(functions).forEach(function (name) {
      var getter = /^(get|is)([A-Z].*)$/.exec(name);
      if (!getter || functions[name].length > 0) return;
      var value = getter[2] === 'UUID' ? 'UUID' : getter[2].charAt(0).toLowerCase() + getter[2].substring(1);
      var setter = made['set' + getter[2]];
      Object.defineProperty(made, value, {
        configurable: true,
        get: function () { return this[name](); },
        set: function (to) { if (setter) setter.call(this, to); }
      });
    });
    return made;
  }

  function make(of, fields) {
    var made = Object.create(of);
    Object.keys(fields).forEach(function (name) { made[name] = fields[name]; });
    return made;
  }

  // ---- what is remembered ----

  var Memory = kind(null, {
    get: function (key) { return this._get(String(key)); },
    put: function (key, value) { this._set(String(key), value); },
    has: function (key) { return this._get(String(key)) != null; },
    remove: function (key) { this._set(String(key), null); }
  });

  function memory(get, set) { return make(Memory, {_get: get, _set: set}); }

  // ---- places and items ----

  var Place = kind(null, {
    getX: function () { return Math.floor(this._x); },
    getY: function () { return Math.floor(this._y); },
    getZ: function () { return Math.floor(this._z); },
    add: function (x, y, z) { return place(this._x + x, this._y + y, this._z + z); },
    subtract: function (x, y, z) { return place(this._x - x, this._y - y, this._z - z); },
    up: function (n) { return this.add(0, n === undefined ? 1 : n, 0); },
    down: function (n) { return this.add(0, n === undefined ? -1 : -n, 0); },
    north: function (n) { return this.add(0, 0, n === undefined ? -1 : -n); },
    south: function (n) { return this.add(0, 0, n === undefined ? 1 : n); },
    east: function (n) { return this.add(n === undefined ? 1 : n, 0, 0); },
    west: function (n) { return this.add(n === undefined ? -1 : -n, 0, 0); },
    distanceTo: function (other) {
      var x = this.getX() - other.getX(), y = this.getY() - other.getY(), z = this.getZ() - other.getZ();
      return Math.sqrt(x * x + y * y + z * z);
    }
  });

  function place(x, y, z) { return make(Place, {_x: x, _y: y, _z: z}); }

  /** The place at the start of these arguments, and how many of them it took. */
  function at(args) {
    return typeof args[0] === 'number' ? {xyz: args[0] + ' ' + args[1] + ' ' + args[2], took: 3}
      : {xyz: args[0].getX() + ' ' + args[0].getY() + ' ' + args[0].getZ(), took: 1};
  }

  var Item = kind(null, {
    getName: function () { return this._name; },
    getDisplayName: function () { return this._title == null ? this._name : this._title; },
    getStackSize: function () { return this._count; },
    setStackSize: function (count) { this._count = count; },
    setCustomName: function (title) { this._title = String(title); },
    hasCustomName: function () { return this._title != null; },
    getLore: function () { return this._lore; },
    setLore: function (lines) { this._lore = lines; },
    isEmpty: function () { return this._count < 1 || this._name === 'minecraft:air'; },
    copy: function () { return make(Item, {_name: this._name, _count: this._count, _title: this._title, _lore: this._lore}); }
  });

  function item(name, count) { return make(Item, {_name: String(name), _count: count, _title: null, _lore: []}); }

  function itemId(what) { return typeof what === 'string' ? what : what.getName(); }

  /** The item as /give wants it. */
  function given(what) {
    var parts = [];
    if (what._title != null) parts.push('custom_name=' + json(what._title));
    if (what._lore.length > 0) parts.push('lore=[' + what._lore.map(json).join(',') + ']');
    return what._name + (parts.length > 0 ? '[' + parts.join(',') + ']' : '');
  }

  // ---- the world ----

  var World = kind(null, {
    getName: function () { return context.levelKey(); },
    broadcast: function (text) { run('tellraw @a ' + json(text)); },
    createItem: function (name, a, b) { return item(name, b !== undefined ? b : a !== undefined ? a : 1); },
    getTime: function () { return run(CLOCK + 'query minecraft:day'); },
    getTotalTime: function () { return run('time query gametime'); },
    setTime: function (time) { run(CLOCK + 'set ' + Math.floor(time)); },
    isDay: function () { return run(CLOCK + 'query minecraft:day') < 12542; },
    setRaining: function (rain) { run('weather ' + (rain ? 'rain' : 'clear')); },
    setBlock: function () {
      var to = at(arguments);
      run('setblock ' + to.xyz + ' ' + arguments[to.took]);
    },
    removeBlock: function () { run('setblock ' + at(arguments).xyz + ' minecraft:air'); },
    playSoundAt: function (pos, sound, volume, pitch) {
      run('playsound ' + sound + ' neutral @a ' + at([pos]).xyz + ' ' + volume + ' ' + pitch);
    },
    spawnParticle: function (particle, x, y, z, dx, dy, dz, speed, count) {
      run('particle ' + [particle, x, y, z, dx, dy, dz, speed, count].join(' '));
    },
    thunderStrike: function (x, y, z) { run('summon minecraft:lightning_bolt ' + x + ' ' + y + ' ' + z); },
    getAllPlayers: function () {
      run('list uuids');
      var found = [], hit;
      var one = /([A-Za-z0-9_.+-]+) \(([0-9a-f-]{36})\)/g;
      var answer = storynpcs.commandOutput();
      while ((hit = one.exec(answer)) != null) found.push(player(hit[2], hit[1]));
      return found;
    },
    getPlayer: function (name) {
      return this.getAllPlayers().filter(function (one) { return one._name == name; })[0] || null;
    },
    getStoreddata: function () {
      return memory(function (key) { return storynpcs.getWorldData(key); },
        function (key, value) { storynpcs.setWorldData(key, value); });
    }
  });

  // ---- players and NPCs ----

  var Entity = kind(null, {
    getUUID: function () { return this._uuid; },
    getX: function () { return number(this._who, 'Pos[0]'); },
    getY: function () { return number(this._who, 'Pos[1]'); },
    getZ: function () { return number(this._who, 'Pos[2]'); },
    getBlockX: function () { return Math.floor(this.getX()); },
    getBlockY: function () { return Math.floor(this.getY()); },
    getBlockZ: function () { return Math.floor(this.getZ()); },
    getPos: function () { return place(this.getX(), this.getY(), this.getZ()); },
    setPos: function (pos) { run('tp ' + this._who + ' ' + at([pos]).xyz); },
    setPosition: function (x, y, z) { run('tp ' + this._who + ' ' + x + ' ' + y + ' ' + z); },
    getRotation: function () { return number(this._who, 'Rotation[0]'); },
    setRotation: function (yaw) { run('execute as ' + this._who + ' at @s run tp @s ~ ~ ~ ' + yaw + ' 0'); },
    getHealth: function () { return number(this._who, 'Health'); },
    getMaxHealth: function () { return run('attribute ' + this._who + ' minecraft:max_health get'); },
    isAlive: function () { return this.getHealth() > 0; },
    kill: function () { run('kill ' + this._who); },
    damage: function (amount) { run('damage ' + this._who + ' ' + amount); },
    addPotionEffect: function (effect, seconds, strength, hide) {
      run('effect give ' + this._who + ' ' + (EFFECTS[effect] || effect) + ' ' + seconds + ' ' + strength + ' ' + !!hide);
    },
    clearPotionEffects: function () { run('effect clear ' + this._who); },
    addTag: function (tag) { run('tag ' + this._who + ' add ' + tag); },
    removeTag: function (tag) { run('tag ' + this._who + ' remove ' + tag); },
    hasTag: function (tag) {
      run('tag ' + this._who + ' list');
      return storynpcs.commandOutput().split(/[\s,\[\]:]+/).indexOf(String(tag)) >= 0;
    },
    getWorld: function () { return make(World, {}); }
  });

  var Player = kind(Entity, {
    getName: function () { return this._name; },
    getDisplayName: function () { return this._name; },
    getType: function () { return 1; },
    getTypeName: function () { return 'minecraft:player'; },
    message: function (text) { run('tellraw ' + this._who + ' ' + json(text)); },
    setHealth: function (health) {
      // A command can only hurt or heal a player.
      var more = health - this.getHealth();
      if (more < 0) this.damage(-more);
      else if (more > 0) {
        run('effect give ' + this._who + ' minecraft:instant_health 1 '
          + Math.max(0, Math.round(Math.log(more / 4) / Math.LN2)));
      }
    },
    giveItem: function (what, count) {
      return typeof what === 'string' ? run('give ' + this._who + ' ' + what + ' ' + (count === undefined ? 1 : count)) > 0
        : !what.isEmpty() && run('give ' + this._who + ' ' + given(what) + ' ' + what.getStackSize()) > 0;
    },
    inventoryItemCount: function (what) { return run('clear ' + this._who + ' ' + itemId(what) + ' 0'); },
    removeItem: function (what, count) {
      var many = count !== undefined ? count : typeof what === 'string' ? 1 : what.getStackSize();
      if (this.inventoryItemCount(what) < many) return false;
      run('clear ' + this._who + ' ' + itemId(what) + ' ' + many);
      return true;
    },
    removeAllItems: function (what) { run('clear ' + this._who + ' ' + itemId(what)); },
    getMainhandItem: function () {
      var held = read(this._who, 'SelectedItem.id');
      return held == null ? item('minecraft:air', 0) : item(held.replace(/"/g, ''), number(this._who, 'SelectedItem.count'));
    },
    getExpLevel: function () { return run('experience query ' + this._who + ' levels'); },
    setExpLevel: function (level) { run('experience set ' + this._who + ' ' + level + ' levels'); },
    getGamemode: function () { return number(this._who, 'playerGameType'); },
    setGamemode: function (mode) { run('gamemode ' + (GAME_MODES[mode] || mode) + ' ' + this._who); },
    playSound: function (sound, volume, pitch) {
      run('execute at ' + this._who + ' run playsound ' + sound + ' neutral ' + this._who + ' ~ ~ ~ ' + volume + ' ' + pitch);
    },
    hasFinishedQuest: function (quest) { return storynpcs.questStatus(this._uuid, id('quest', quest)) == 'COMPLETED'; },
    hasActiveQuest: function (quest) { return storynpcs.questStatus(this._uuid, id('quest', quest)) == 'IN_PROGRESS'; },
    startQuest: function (quest) { storynpcs.questStart(this._uuid, id('quest', quest)); },
    finishQuest: function (quest) { storynpcs.questComplete(this._uuid, id('quest', quest)); },
    stopQuest: function (quest) { storynpcs.questReset(this._uuid, id('quest', quest)); },
    removeQuest: function (quest) { storynpcs.questReset(this._uuid, id('quest', quest)); },
    hasReadDialog: function (dialog) { return storynpcs.hasReadDialogue(this._uuid, id('dialog', dialog)); },
    addDialog: function (dialog) { storynpcs.markDialogueRead(this._uuid, id('dialog', dialog)); },
    removeDialog: function (dialog) { storynpcs.clearDialogueReadMarkers(this._uuid, id('dialog', dialog)); },
    showDialog: function (dialog) { storynpcs.openDialogue(this._uuid, id('dialog', dialog)); },
    getFactionPoints: function (faction) { return storynpcs.factionPoints(this._uuid, id('faction', faction)); },
    addFactionPoints: function (faction, points) { storynpcs.factionAdjust(this._uuid, id('faction', faction), points); },
    getStoreddata: function () {
      var uuid = this._uuid;
      return memory(function (key) { return storynpcs.getPlayerData(uuid, key); },
        function (key, value) { storynpcs.setPlayerData(uuid, key, value); });
    }
  });

  function player(uuid, name) {
    return uuid == null ? null
      : make(Player, {_uuid: uuid, _name: name, _who: String(name).replace(/[^A-Za-z0-9_.+-]/g, '')});
  }

  var Timers = kind(null, {
    start: function (n, ticks, repeat) {
      storynpcs.setTemp('timer_' + n, repeat ? Math.max(1, ticks) : 0);
      storynpcs.startTimer('cnpc_' + n, Math.max(1, ticks));
    },
    forceStart: function (n, ticks, repeat) { this.start(n, ticks, repeat); },
    has: function (n) { return storynpcs.getTemp('timer_' + n) != null; },
    stop: function (n) {
      storynpcs.setTemp('timer_' + n, null);
      return storynpcs.cancelTimer('cnpc_' + n);
    }
  });

  var Npc = kind(Entity, {
    getName: function () { return storynpcs.npcName(); },
    getType: function () { return 2; },
    getX: function () { return storynpcs.npcX(); },
    getY: function () { return storynpcs.npcY(); },
    getZ: function () { return storynpcs.npcZ(); },
    say: function (text) { storynpcs.say(String(text)); },
    sayTo: function (player, text) { storynpcs.sayTo(player.getUUID(), String(text)); },
    setHealth: function (health) { storynpcs.setNpcHealth(health); },
    setMaxHealth: function (health) { run('attribute @s minecraft:max_health base set ' + health); },
    executeCommand: function (command) { return theirCommand(command); },
    navigateTo: function (x, y, z, speed) { storynpcs.walkTo(x, y, z, speed === undefined ? 1 : speed); },
    clearNavigation: function () { storynpcs.stopWalking(); },
    isNavigating: function () { return storynpcs.isWalking(); },
    setAttackTarget: function (target) {
      if (target == null) storynpcs.stopAttacking();
      else storynpcs.attack(target.getUUID());
    },
    playAnimation: function (n) {
      if (ANIMATIONS[n]) storynpcs.animate(ANIMATIONS[n]);
      else if (n == 0) storynpcs.stopAnimation();
      else storynpcs.hint('playAnimation(' + n + ') does nothing here');
    },
    giveItem: function (player, what) { player.giveItem(what); },
    dropItem: function (what) {
      run('summon minecraft:item ~ ~1 ~ {Item:{id:"' + what.getName() + '",count:' + what.getStackSize() + '}}');
    },
    getTimers: function () { return make(Timers, {}); },
    getStoreddata: function () {
      return memory(function (key) { return storynpcs.getData(key); },
        function (key, value) { storynpcs.setData(key, value); });
    },
    getTempdata: function () {
      return memory(function (key) { return storynpcs.getTemp(key); },
        function (key, value) { storynpcs.setTemp(key, value); });
    }
  });

  // ---- scripted blocks and doors ----

  var Block = kind(null, {
    getX: function () { return Math.floor(storynpcs.npcX()); },
    getY: function () { return Math.floor(storynpcs.npcY()); },
    getZ: function () { return Math.floor(storynpcs.npcZ()); },
    getPos: function () { return place(this.getX(), this.getY(), this.getZ()); },
    getWorld: function () { return make(World, {}); },
    setModel: function (what) { storynpcs.setLook(itemId(what)); },
    setBlockModel: function (name) { storynpcs.setLook(String(name)); },
    setRedstonePower: function (power) { storynpcs.setPower(power); },
    getRedstonePower: function () { return storynpcs.power(); },
    setLight: function (light) { storynpcs.setLight(light); },
    getLight: function () { return storynpcs.light(); },
    setIsPassible: function (passible) { storynpcs.setSolid(!passible); },
    getIsPassible: function () { return !storynpcs.isSolid(); },
    setOpen: function (open) { storynpcs.openDoor(!!open); },
    getOpen: function () { return storynpcs.isDoorOpen(); },
    remove: function () { run('setblock ~ ~ ~ minecraft:air'); },
    executeCommand: function (command) { return theirCommand(command); },
    getTimers: Npc.getTimers,
    getStoreddata: Npc.getStoreddata,
    getTempdata: Npc.getTempdata
  });

  // ---- events ----

  var Api = kind(null, {
    executeCommand: function (world, command) { return theirCommand(command); }
  });
  var api = make(Api, {});

  var Event = kind(null, {
    // Here the script runs after the game has done it.
    setCanceled: function (canceled) { storynpcs.hint('setCanceled does nothing here'); }
  });

  function event() {
    return make(Event, {
      npc: context.npcUuid() == null ? null : make(Npc, {_who: '@s', _uuid: context.npcUuid()}),
      block: context.block() == null ? null : make(Block, {}),
      player: player(context.playerUuid(), context.playerName()),
      API: api
    });
  }

  shared.Java = {
    type: function (name) {
      if (/\.NpcAPI$/.test(name)) return {Instance: function () { return api; }};
      throw new Error('Java classes cannot be used in StoryNPCs: ' + name);
    }
  };
  shared.print = function (text) {
    if (typeof storynpcs !== 'undefined') storynpcs.log(String(text));
  };
  shared.log = shared.print;

  /** Gives the functions of a script the names and the events that StoryNPCs has. */
  shared.__cnpc = function (script) {
    var theirs = {};
    ['init', 'tick', 'interact', 'damaged', 'died', 'target', 'targetLost', 'timer', 'dialog', 'dialogOption',
      'redstone', 'clicked', 'collide', 'doorToggle']
      .forEach(function (name) { theirs[name] = typeof script[name] === 'function' ? script[name] : null; });

    function hook(name, call) {
      script[name] = function () {
        // A script may call its own function that has the name of a hook.
        if (arguments.length > 0 && theirs[name]) return theirs[name].apply(this, arguments);
        if (context.owner() != null) call(event());
      };
    }

    if (theirs.init) hook('init', function (e) { theirs.init(e); });
    if (theirs.interact) hook('interact', function (e) { theirs.interact(e); });
    if (theirs.damaged) hook('damaged', function (e) { e.source = e.player; theirs.damaged(e); });
    if (theirs.died) hook('killed', function (e) { e.source = e.player; theirs.died(e); });
    if (theirs.target) hook('target', function (e) { e.entity = e.player; theirs.target(e); });
    if (theirs.targetLost) hook('target_lost', function (e) { e.entity = e.player; theirs.targetLost(e); });
    if (theirs.clicked) hook('clicked', function (e) { theirs.clicked(e); });
    if (theirs.collide) hook('touch', function (e) { e.entity = e.player; theirs.collide(e); });
    if (theirs.doorToggle) hook('door', function (e) { theirs.doorToggle(e); });
    if (theirs.redstone) {
      hook('redstone', function (e) {
        e.prevPower = storynpcs.getTemp('received_power') || 0;
        e.power = storynpcs.receivedPower();
        storynpcs.setTemp('received_power', e.power);
        theirs.redstone(e);
      });
    }
    if (theirs.timer) {
      hook('timer', function (e) {
        var name = String(context.timerName());
        if (name.indexOf('cnpc_') != 0) return;
        e.id = parseInt(name.substring(5), 10);
        var again = storynpcs.getTemp('timer_' + e.id);
        if (again > 0) storynpcs.startTimer(name, again);
        else storynpcs.setTemp('timer_' + e.id, null);
        theirs.timer(e);
      });
    }
    if (theirs.tick) {
      // Theirs runs twice a second.
      var ticks = 0;
      hook('tick', function (e) { theirs.tick(e); });
      var every = script.tick;
      script.tick = function () {
        if (++ticks % 10 == 0) every();
      };
    }
    if (theirs.dialog || theirs.dialogOption) {
      hook('dialog', function (e) {
        if (context.dialogueId() == null) return;
        function shown(node) {
          var n = node == null ? -1 : idNumber(node);
          return {getId: function () { return n; }, id: n};
        }
        if (context.dialogueOption() >= 0 && theirs.dialogOption) {
          var slot = context.dialogueOption();
          e.dialog = shown(context.dialogueFrom());
          e.option = {getSlot: function () { return slot; }, slot: slot};
          theirs.dialogOption(e);
        }
        if (!theirs.dialog || context.dialogueNode() == null) return;
        e.dialog = shown(context.dialogueNode());
        theirs.dialog(e);
      });
    }
  };
})(this);
