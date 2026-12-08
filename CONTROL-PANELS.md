# Control panels: building and wiring a control room

Player guide and CC reference for the control panel system (design in `CONTROL-PANELS-SPEC.md`, plant
signals in `SIGNALS.md`). Panels are boards you cover with instruments and controls and wire to the plant,
to each other, to redstone, or to ComputerCraft. **Nothing on a panel acts by itself:** a control commands the
plant only when a player (or a CC program the player wrote) operates it. **The one exception is a relay you build:** the
interlock relay (section 6.7) is hardware with no setpoint, channel or plant knowledge of its own, and when the numbers and
wiring *you* gave it say it has tripped, its own trip fires its sinks once. It is the player's logic, not the mod's.

Components shipped with the wiring layer: nameplate and indicator lamp. The input components (pushbutton,
switches, knobs), the annunciator, the gauges and the displays are added by their own steps of the build
order and plug into the same wiring; the worked example below names them as the spec does.

## 1. The tools

| Item | Use |
| --- | --- |
| Panel blocks (vertical, benchboard, console) | Place them side by side; blocks of one style and facing whose faces line up form a **group** |
| Component items | Right-click a panel face to place (sneak-click cycles the size). The ghost is green when it fits |
| Panel wrench | Right-click a component: label, colours and other settings. Sneak-right-click removes it. Sneak-right-click on a bare spot of a panel (or on trim or furniture) changes its **finish**, see "Finishes" |
| **Panel linker** | Wires components. See below |
| **Networking Wrench** | Selects a device, shows its lines and Networking screen, names machines and wires components. See below |
| *Tool in hand* | While the Panel Wrench, the Networking Wrench or the Panel linker is in either hand, a click or scroll on a component is only the tool's: it never presses, holds, turns or toggles the control (client and server both refuse). A tool with no action for that spot does nothing |
| **Mimic tape** | Draws flow lines with arrows on the board face: see section 2d |

### Finishes

Panel bodies, trim blocks and the room furniture come in five paint finishes, as seen in real plants:

| Finish | Paint | Bezel | Where it comes from |
| --- | --- | --- | --- |
| seafoam (default) | `A7BCAE` | `7D9284` | the original General Power green; every block placed before finishes existed |
| cream | `DDD6BB` | `A8A38E` | US and French rooms, VVER-440 (CR-FURNITURE-PWR-RESEARCH.md) |
| tan | `C2AE8A` | `9A8A6C` | Shearon Harris beige with brown trim |
| grey | `B4B9BC` | `8A9092` | Sizewell B, Qinshan pale grey |
| light blue | `9CC4D6` | `7499AA` | the owner's simulator (its panel is `5F8A9B` in the screenshot, under that game's lighting) |

**Changing it:** hold the panel wrench and **sneak-right-click** a bare spot of a panel (no component under the crosshair),
or any end cap, header, plinth, corner or piece of furniture. Each click steps to the next finish (the chat bar names it).
Clicking a mounted component with the same gesture still removes the component, so the finish gesture only works where
that would do nothing. A multi-block piece (a duplex column, a 2 m control desk, a 2 high cabinet, the supervisor desk, a wall display)
changes as one; a single panel changes alone, so a run can be mixed. Grouping and mounting do not look at the finish:
components span blocks of different finishes, and they are untouched by a repaint.

**Saves and items:** the finish is the blockstate property `finish`; a block with none (an old save) is seafoam. A dropped
block keeps its finish as the item's vanilla `block_state` component (none for seafoam), and placing the item gives every
block of the piece that finish. Pick block gives the finished item.

**How it is drawn:** the painted materials of the OBJ models (`face`, `paint`, `bezel`, `back`, `cheek`, `cabinet`, and the
furniture's `paint`, `bezel`, `top` and the mimic and display `frame`) have a `neoforge_TintIndex`; their textures are grey
(`art/models/control_panel_trim/make_textures.py`, level 230), and `PanelFinishColors` multiplies in the finish colour for
blocks and for item icons. Dark trim, kick plinths, hoods, screens, louvres and handles have no tint and keep their colour.
The annunciator strip, canopy and vent are pictures of a window box and a grille, and keep their seafoam border in every
finish. Colours are in `PanelFinish.java`; a new finish is one more enum value and one more loot table child per block.

### Keys

The mod's own keys are in **Options > Controls**, under **Realistic BWR**, and are saved in `options.txt` like any other key. The size
picker and the tape mode work only with their item in a hand and no screen open, and their defaults are keys the game does not use; the
wheel key is the exception, and shares the middle button with Pick Block (below).

| Key (default) | Action |
| --- | --- |
| **Panel part: pick a size** (Left Alt) | Hold it and click with a panel part in hand to open the size picker |
| **Mimic tape: switch mode** (Right Shift) | Hold it and scroll the wheel with the tape in hand to switch draw, erase and edit |
| **Turn controls with the wheel** (middle mouse button) | Hold it and scroll over a knob, thumbwheel, selector or switch to turn it. Without it held the wheel changes the hotbar slot as usual, so a stray scroll cannot move a control. Does nothing with a panel tool in hand |

**The wheel key and Pick Block.** The middle mouse button is also the game's **Pick Block**, so Controls shows the pair in red; this is
expected and left as it is (hiding it would need a conflict context that clashes with no in-game key, which would also hide a real
clash when the key is moved onto, say, Swap Hands). While the crosshair is on a scrollable component the pick-block press is cancelled
(no block is picked, the hand does not swing), so holding the wheel there never picks the panel; anywhere else Pick Block works as usual. Move
the wheel key to a keyboard key and it works the same way (hold it and scroll); Pick Block is then the game's again everywhere. Nothing is
sent to the server differently: the turn packet is the same, only the client's choice of when to send it changed.

Everything else on a panel uses the game's own keys, so rebind those in the same screen: **Use Item / Place Block** operates a control
(hold it to hold a pushbutton or a spring-return switch in; hold it and, with the wheel key above held, scroll to turn a push-to-turn knob), and **Sneak** is the "sneak" of every sneak-click in this document (it is the player's sneak state, which the server also sees, so it
is the game's Sneak key, or Toggle Sneak, and not a key of the mod). Inside the mod's screens the usual keys stay fixed: Esc closes,
Enter confirms a text box, Tab and Shift+Tab move between fields, the arrow, Home, End and Page keys move through lists, sliders and
maps, and Shift-click steps by 10 (or crafts a full batch) in the steppers and the Fabrication Desk.

### Panel keys, the Key Machine and the Reactor Mode Switch

**Cut keys.** A **Key Blank** (`bwr:key_blank`, two from an iron ingot and a nugget; steel with Mekanism) is cut on a **Key Machine** (`bwr:key_machine`, right-click; iron, redstone and a stonecutter) into a **Panel Key** (`bwr:panel_key`) that carries a hidden bitting code in the `bwr:key_cut` data component: a random 64-bit number that is never shown. Its tooltip shows only a short key number (`Key no. 4F2A`, the low 16 bits) and an optional **tag name** typed in the machine. Put a blank in the left slot and take the new key from the right: it has a fresh code. Put a cut key in the middle slot (the original) as well and the output is a **duplicate** with the same code; the original is kept and only the blank is used up. A duplicate with no tag typed keeps the original's tag. The slots are not stored in the block: closing the screen gives back what is left in them. Cut keys and the old anvil-named keys are the same item; the old, uncut key is unchanged and still crafts as before.

**Keying a lock.** The Key Switch and the Reactor Mode Switch are keyed to a bitting. A lock with no bitting and no old text code is *unkeyed*.
- **Key Switch:** sneak-click an unkeyed switch with a cut key in either hand: it is keyed to that key (the action bar says so; the switch does not turn). From then on only a key with that bitting turns it, and its `KeyCode` text is not used. To **re-key**, sneak-click holding the key that fits in one hand and a different cut key in the other: it is re-keyed to the other key. Without the current key nothing happens. In the wrench screen, **Forget the key** clears the bitting (anyone with panel edit rights can do it, as they can already turn Requires key off).
- **Reactor Mode Switch:** an unkeyed one takes no old key; the first cut key clicked on it keys it and goes in (below).
- **Old locks are unchanged.** A Key Switch whose `KeyCode` is a text name still takes a key with that name in an anvil, exactly as before; nothing is migrated and nothing is renamed in the saves. Only a lock keyed with a cut key refuses named keys.

There is no owner or claim on a panel, so "who may re-key" is the key itself (above) or the wrench's edit rights, the same permission as any other panel setting.

**What this does and does not stop.** It stops a player without a key cut for that lock from turning the switch (and so from, say, starting SLC through it). It does not stop a player in creative mode, a player with panel edit rights (the wrench can turn Requires key off or forget the key), a computer wired to the same signal, or anyone you hand a key or a duplicate to. It is not a secret: whoever holds a key can copy it on a Key Machine.

**Putting SLC behind a key.** The SLC pump takes the `run` command (SIGNALS.md, ECCS pump). Place a **Key Switch** on the panel and key it (above). Wire its output `state` to the SLC pump's `run` in the linker as an output sink (the Key Switch is the start / stop control; its on position starts the pump). Give the key only to the operators who may inject boron. Nothing else changes: the pump, its piping and its other controls are as they were.

**Reactor Mode Switch (`bwr:reactor_mode_switch`).** A keyed four position maintained selector with a bronze key-removable handle: **S/D (shutdown), REFUEL, START & HOT STBY, RUN** (legends editable in the wrench screen, `Names`; a `|` in a legend splits it over the model's two anchors for that position, as the default `START &|HOT STBY` does (a model without a second anchor prints the bar as a space); the outputs are named `shutdown`, `refuel`, `startup`, `run`). A click on the right half turns it one position up toward RUN, the left half one down, and the wheel key and scroll do the same; it stops at the ends and stays where it is put, across a restart. Outputs: `position` (0 to 3) and one 0 / 1 output per position, `shutdown`, `refuel`, `startup`, `run`. It only reports its position: **nothing in the mod acts on the plant because of it.** Real plants wire it into their own logic (the protection system, rod block and interlock logic, scram bypasses); here you do that with relays and the linker, as for any control. Its handle sits at -67.5, -22.5, +22.5 and +67.5 degrees (`ModeSwitchData.DETENT_DEGREES`). Each accepted turn makes one sound: a heavy clunk (`bwr:mode_switch_turn`) for a step clockwise toward RUN, a lighter click (`bwr:mode_switch_return`) for a step back toward S/D; a refused turn, a turn against an end stop and putting the key in or taking it out are silent (both sounds are synthesised, see SOUND-CREDITS.md).
- **The key.** The handle turns only with the key. Click with a fitting key in hand to **put the key in**: it leaves the hand and is kept in the switch, and the switch then turns for anyone. **Sneak-click** takes it out again, only at the positions marked *key removable*: SHUTDOWN and REFUEL by default (`Key comes out at position 1..4` in the wrench screen). A scroll while holding the fitting key turns the handle without putting the key in. A key left in the switch drops when the switch or its panel block is removed, and is kept across saves. *Requires key* off makes it an ordinary selector: a key left inside when you turn it off is given back (to your hand, else your inventory, else dropped), and the key you get back is the one that went in, with its name and everything else on it.
- **Computers.** It appears in the `bwr_panel` peripheral (`list`, `get`, `getInputs`, the `bwr_panel_input` event) like any control. A computer cannot turn it: `set` writes inputs and the switch has none.
- Size: three square sizes, 8x8, 10x10 (a new item) and 14x14 cells, chosen by the owner from all the square sizes side by side; the size includes the sweep of the handle, so the plate covers about 70 % of it. Every other size the switch had before its release (8x10, 12x14, 2x3, 3x4, 4x6, 6x8, 11x11, 12x12, 4x4, 6x6, 16x16) is retired: not offered, but a stack or a placed switch of that size keeps it. Crafted with a Key Switch, a Rotary Selector and a copper ingot (bronze with Mekanism). Its model is `ge_sb_mode_key`, a keyed four position escutcheon.
- **Which positions let the key out** is the part not confirmed: public NRC material (Information Notices 80-45 and 83-42, TSTF-542) names the switch (an SB-1 on many BWRs), its positions and what each one allows, but I did not find a public statement of the positions at which the key can be removed. SHUTDOWN and REFUEL are the default here and can be changed per switch.

### Component sizes

A panel block face is a 16 x 16 grid of cells (one cell is 1/16 block, 6.25 cm). **The instruments and controls
start at twice their real size** (see "Real sizes" below), except where the size table below gives a new default (the pushbutton,
lamp, annunciator window, annunciator control module and RPS trip, since alpha.60); the older, bigger sizes are one click away. Right-click air
with the item (or sneak-click a panel) to cycle through the sizes **from the smallest to the biggest**, or
**hold the size-picker key (Alt by default) and click** with the item in hand to open the size picker (see "Keys" below): a list of every size of that type with its size in
cells, its real size in centimetres, an outline of the footprint and a marker on the current one; click a row to
choose it (the list scrolls with the wheel and a scrollbar when it is long). A component may span up to 4 x 4
blocks; the two core displays (below) are the exception and may span up to 8 x 8, because a 185-rod core is
96 cells across.

The table below lists the sizes in the order of the lists in the game files (the real sizes, which were added last,
are at the end of each row and marked **real**); a new item starts at the size marked **default**, an item you already
hold with a size chosen keeps it, and a component already on a panel keeps the size it was placed at.

**Retired sizes (alpha.60).** The buttons, lamps and indicators have a new size table. A size that is *retired* is no
longer offered: it is left out of the size picker and out of right-click cycling (and the picker refuses it if a client
asks for it), but it stays on the type's list, so an item stack that already holds it places that size, and a part already
on a panel keeps its size, loads at it and drops an item with the same size. Retired sizes are in the table below in
~~strikethrough~~ and **new** sizes (appended to the end of the lists) in bold. The mechanism is `Footprints` (one helper,
`Footprints.offered(type)` is the list the picker and the cycle use) over each type's `retiredFootprints()`; the switches
use the same one.

| Component | Sizes (cells) |
| --- | --- |
| Pushbutton | 6x6, 8x8, ~~1x1~~, ~~2x2~~, **new** 3x3, 4x4 (**default**) |
| Toggle switch | 6x8, 8x10, 2x2, 4x4 (the default); retired 1x1 |
| Key switch | 6x8, 8x10, 2x4, 3x4 (the default), 4x6; retired 1x2 |
| Rotary selector | 8x10, 12x14 (the extra rows hold the position name), 2x4, 4x6 (the default), 6x8; retired 1x2, 2x3 |
| Setpoint knob | 8x8, 12x12, 2x2, 4x4 (the default), 6x6; retired 1x1 |
| Control switch | 8x12 (the default), 12x16, 6x9; retired 1x2, 2x3 |
| Thumbwheel | 3 cells wide per digit, 6 tall: 9x6 (3 digits), 3x6 to 24x6 (1 to 8 digits); **real** 1 cell wide per digit, 2 tall: 3x2 (3 digits), 1x2 to 8x2; **default** 6x4 (3 digits, 2 wide and 4 tall each) |
| Lamp | 4x4, 6x6, ~~1x1~~, 2x2 (kept for packed indicator strips), **new** 3x3 (**default**) |
| Annunciator window (old part `annunciator`, no longer craftable) | 12x8, 16x12 (**default** since alpha.66), ~~1x1~~, ~~2x2~~, **new** 8x6, 8x8; alpha.66 adds 6x4, 3x6, 4x6 |
| Annunciator box (`annunciator_box`, a grid of tiles, each a full window) | 16x12 (**default**), 12x8, 8x8, 8x6, 6x4, 4x6, 3x6 |
| Annunciator control module | 24x6, ~~2x1~~, ~~4x2~~, **new** 16x4, 32x8 (**default**) |
| Bar graph | 3x24, 3x12, 3x16, 3x32 and the same lying down (24x3 ...); one segment per 2 cells; ~~1x3~~, ~~3x1~~, ~~1x6~~, ~~6x1~~, 2x6 (**default**), **new** 6x2 |
| Round dial | 12x12, 16x16, 20x20, 24x24, 32x32, ~~2x2~~, ~~3x3~~, 4x4 (**default**), **new** 6x6, 8x8 |
| Edgewise meter | vertical 6x16, 6x24, 8x24, 8x32, ~~1x3~~, 2x6 (**default**), **new** 3x8; horizontal 16x6, 24x6, 24x8, 32x8, ~~3x1~~, 6x2 (**default**), **new** 8x3 |
| Bar gauge | 10x16 (one block tall), 8x16, 12x24, 16x32, ~~1x3~~, 2x6 (**default**), **new** 4x16 |
| RPS trip assembly | 16x8, 24x12, 32x16, ~~2x1~~, ~~4x2~~, **new** 8x4, 12x6 (**default**) |
| Push-to-turn switch | 8x8, 12x12, 16x16, 2x2, 4x4 (the default), 6x6; retired 1x1 |
| Controller station (manual/auto) | 8x16, 12x24; the real tail, **twice real** first: 6x12 (new items start here), **real** 3x6, 4x8, **real** 2x4 |
| Synchroscope | 12x16, 15x20, 20x26; **twice real** 6x8 (default), **real** 3x4, 4x6, **real** 2x3 |
| Two-pen strip recorder | 16x16, 24x24, 32x32; **twice real** 6x6 (default), **real** 3x3, 4x4, **real** 2x2 |
| Joystick bypass switch | 4x4, 8x8, 12x12, 16x16, 6x6 (the default); retired 1x1, 2x2 |
| LED rod pattern display | 51x51; **twice real** 34x34 (2 cells a rod, default), **real** 17x17 (1 cell a rod, the 185 rod core), **real** 26x26 (the biggest core) |
| Plant computer (safety parameter display) | 64x48 (4 x 3 blocks, the default), 32x24, 32x32, 48x32, 48x48, 64x32, 64x64 |
| Strip-chart recorder | 16x16, 24x16, 32x24 |
| Paperless recorder | DX1000 16x16 (one block, the default), 12, 20, 24; DX2000 32x32 (2 x 2, twice a DX1000), 40, 48; all square |
| 7- and 16-segment display | 5 cells wide per digit, 8 tall: 20x8 (4 digits), 1 to 12 digits; 2 cells wide per digit, 4 tall: 8x4 (4 digits, **default**); ~~1 cell wide per digit, 2 tall: 4x2 (4 digits), 1x2 to 8x2~~; **new** 6 tall (3 cells a digit): 9x6 (3 digits), 12x6, 18x6; **new** 4 tall: 6x4 (3 digits), 12x4 |
| Character LCD | 3 cells wide per character, 4 tall per row: 48x8 (16 x 2), 1 to 4 rows of 8 to 20 characters |
| Graphic display | 32x32 (2 x 2 blocks), 16x16, 48x48, 64x64 and rectangles; 2 pixels per cell |
| Mimic line | 3 cells thick: 16x3, 8x3, 4x3, 3x3, 32x3, 64x3 and vertical; corners and tees 6x6 to 16x16 |
| Mimic symbol | 6x6, 8x8, 10x10, 12x12 |
| Mimic path (tape, not a component) | none: free points on the cell grid, 2 to 64 points, across blocks |
| Nameplate | 4 cells tall: 16x4, 8x4, 24x4, 32x4, 48x4, 64x4, 24x6, 32x8; valve plates 32x10, 24x8, 32x12 |
| Full core display | 96x96, 128x128, 64x64, 80x80, 112x112, 48x48, 128x96, 128x80, 112x80 (up to **8 x 8 blocks**) |
| Rod select matrix | 64x64, 48x48, 80x80, 96x96, 112x112, 128x128, 32x32 (up to 8 x 8 blocks) |

The General Power target pistol and the Westingapartment heavy-duty pistol read best at 12x16 (their style table row says so, and the
showcases use it); a new control-switch item is 8x12, the first size of its list, and 12x16 is one click away. The
control switch is the one type that does not start at twice its real size: the owner placed the 8x12 and the 12x16 side
by side and found the 8x12 exactly the right size (the 12x16 is for other panels). Explicit item
sizes and already placed components keep their dimensions; changing a placed switch's style does not resize its
occupied panel area.

**Switch sizes: retired and added.** The owner asked for more intermediate switches (6x6, or 4x4) and for the smallest ones to go. The
switch parts (toggle, key switch, rotary selector, setpoint knob, control switch, push-to-turn, joystick bypass) now have a **retired**
size or two in the table above, and a few new sizes. A retired size stays on the type's list at its index and nothing else changes for it:
an item stack that holds it still places at that size, a placed component keeps its width and height through a save and a reload, and the
item it drops holds the same index. It is only no longer offered: the size picker does not list it, right-clicking air does not cycle to
it, and the picker's packet is refused for it (all of that is `Footprints.offered` / `Footprints.retired`, read from the
`retiredFootprints()` of the type). The new sizes are appended to the end of the lists, so no stored index moved. A new item starts at the
new default: toggle 4x4, key switch 3x4, rotary selector 4x6, setpoint knob 4x4, push-to-turn 4x4, joystick bypass 6x6 (the control switch stays
8x12). The thumbwheel is unchanged. The "real size" notes below give the physical size the old defaults were doubled from; for these seven
parts they no longer decide the default.

#### Real sizes

(This section is the history of the real sizes. Since alpha.60 the buttons, lamps and indicators follow the size table above: the
exact real sizes of the pushbutton, lamp, annunciator window, annunciator control module, RPS trip, bar graph, dial, edgewise meter,
bar gauge and the 2 tall segment display are retired, and the defaults of the pushbutton, lamp, annunciator window, control module and
RPS trip are the new ones, not twice the real size.)

A real control board about 4 m wide holds dozens of instruments, but with the sizes above only a few fit: each part
was five to ten times its real size. The instruments and controls below now have a real size, rounded to whole cells
(1 cell = 6.25 cm = 2.46 in, at least 1 cell). A new item places **twice that in each dimension** (the owner's
decision after the first release: at the exact real size the parts were too small to work); the exact real size is
the next pick down. The paperless recorders (their
DX1000 and DX2000 sizes are fixed), the core displays, the rod select matrix, the LCD and graphic displays, the strip
chart, the nameplates and the mimic pieces are unchanged.

| Part | Real size | Source | Exact real cells, then the default |
| --- | --- | --- | --- |
| Round dial | GE AB-40 meter cover 4.33 in (11 cm); 6 in round meter | model README (art/models/panel/meters); 6 in is an estimate | 2x2, 3x3; **4x4** |
| Edgewise meter | GE Type 180, 6.04 x 2.29 in (15.3 x 5.8 cm) | model README (meters) | vertical 1x3, horizontal 3x1; **2x6**, **6x2** |
| Control switch | breaker control escutcheon about 2.5 x 3.5 in (6 x 9 cm); the General Power target pistol model itself is 4.4 x 6.6 in (11 x 17 cm) | estimate; model README (ge_sb) | 1x2, 2x3 (both retired); the default is **8x12** (see below) |
| Key switch | keyed escutcheon 3 x 4 in (7.6 x 10 cm) | model README (ge_sb) | 1x2 (retired); 2x4; the default is now **3x4** |
| Rotary selector | GE selector plate 3.5 x 4.4 in (8.9 x 11 cm); oiltight knob plate 2 x 2.5 in | model README (ge_sb, oiltight) | 1x2, 2x3 (retired); 2x4; the default is now **4x6** |
| Setpoint knob | 2.25 in knob (5.7 cm); 4 in knob | model README (pushbuttons); 4 in is an estimate | 1x1 (retired); 2x2; the default is now **4x4** |
| Toggle switch | heavy duty toggle on its plate, about 6 cm | estimate | 1x1 (retired); 2x2; the default is now **4x4** |
| Pushbutton | 30.5 mm oiltight operator, plate 2 in (5.1 cm) | model README (pushbuttons) | 1x1; **2x2** |
| Lamp | 30.5 mm indicating light, 1.1 to 1.7 in (2.8 to 4.3 cm) | model README (pushbuttons, oiltight) | 1x1; **2x2** |
| RPS trip assembly | the owner's CAD, 4.8 x 2.44 in (12.2 x 6.2 cm) | NEW-HARDWARE-SPEC.md | 2x1; **4x2** |
| Push-to-turn switch | the owner's CAD, 2.3 x 2.2 in (5.8 x 5.6 cm) | NEW-HARDWARE-SPEC.md | 1x1 (retired); 2x2; the default is now **4x4** |
| Annunciator window | tile 2.8125 x 2.625 in (7.1 x 6.7 cm); a double size window | CR-PANELS-BWR-RESEARCH.md; the double size is not real | 1x1, **2x2** |
| 7- and 16-segment display | a 4 digit panel meter window; each digit is made 1 x 2 cells (6 x 12.5 cm), larger than a real LED digit (about 1 x 1.4 cm) because a cell is the smallest step | estimate | 4x2 (4 digits), 1x2, 2x2, 3x2, 6x2, 8x2; **8x4** (4 digits) |
| Thumbwheel | a real digit is under 1 cm wide; each digit is made 1 x 2 cells | estimate | 3x2 (3 digits), 1x2, 2x2, 4x2, 5x2, 6x2, 8x2; **6x4** (3 digits) |
| Bar graph | an LED bar column or row, one cell thick | estimate | 1x3, 3x1, 1x6, 6x1; **2x6** |
| Bar gauge | the owner's CAD, a case 5 x 20 cm (0.8 x 3.4 cells) | NEW-HARDWARE-SPEC.md | 1x3; **2x6** |

The sizes are appended at the end of each list, so the index an item stack stores (the `component_variant` it was
cycled to) and the size saved with every placed component mean what they always did; a bare stack (no stored size)
is the one thing that changed, and it now places twice the first real size (the doubled sizes are appended after the
exact real ones, on the list like any other: a dial's list is 12x12 ... 32x32, 2x2, 3x3, 4x4). The cycling and the picker list the sizes by
area, smallest first. A component dropped from a panel always keeps its size in the item (also the first entry of a
list, which used to be left unset).

**Bar gauge.** Its real size is 1x3 and a new one places 2x6. Its three size-assuming assertions in `BarGaugeTests`
(the scale at least 1.5 cells clear of the bottom and 0.5 of the top, the channel right of 1.5 cells of scale, and a
channel under a fifth of the width) are now shares of the case, so they test the same layout at every size: 1.5 and
0.5 cells of its 16 tall (0.09375 and 0.03125 of the case's height), the channel at least 0.4 of the case's width
from its case's left edge, and a channel of at most 0.25 of the case's width (the CAD's is 0.216).

Small parts keep their look: the procedural placeholders (annunciator, toggle, bar graph, thumbwheel, segment
display, and every classic look) scale their elevation with a component under 3 cells across, so a 1-cell lamp is not
a post, an annunciator window's bezel is a tenth of a cell instead of three quarters, and the corner flag shrinks with
the window. A bar graph under 3 cells thick has two segments per cell, a segment display or thumbwheel under 8 (6)
cells tall has one digit per cell. Everything 3 cells across or more draws exactly as before. A block can own up to
256 components by default now (`maxComponentsPerBlock`, was 64: a block face of 1x1 windows holds 256); a
`bwr-panels.toml` written by an earlier version keeps its own value, delete the line to take the new default.

**Annunciator boxes.** Annunciator windows that touch along a whole side draw as ONE box, like the reference boards: a
thin dark gap between the windows and one shared dark recessed frame, with a bezel lip, round the group. Nothing is
configured and nothing is sent: each client works the frame out from the windows of the panel group it already has
(`AnnunciatorBoxes`, a pure edge detection in `AnnunciatorBox`), so windows in different blocks of one group join, a
window beside a gap or another part keeps its own frame on that side, and an L of windows gets an inside corner. A window
by itself looks like a bezelled tile as before. Lit colour and flash are unchanged: the tile is full-bright when lit (a
dim version of its colour when off), the lettering is a dark tone of the colour on a white or amber tile and light on a
red one, and dim when off. The legend is up to **four lines** (Engraved line 1 to 4 in the wrench screen; lines 3 and 4
are saved only when used), each centred, one scale for all (`AnnunciatorLayout`). (The header strip no longer has
decorative windows to label: it is a plain board that takes these.)

**Annunciator control module** (`annunciator_control`; 24x6, 16x4 and 32x8, the default; 2x1 and 4x2 are retired): ACK, RESET, SILENCE and TEST
pushbuttons in one part. Each output (`ack`, `reset`, `silence`, `test`) is 1 while held, like a pushbutton, and only
one button is held at a time; the quarter of the face a click lands on picks the button. ACK and RESET do what a
pushbutton with that role does (`AnnunciatorGroups`, once per press, for the module's **Annunciator group**), nothing
more. SILENCE mutes the board's horn and the ring-back bell without acknowledging anything. ACK and RESET reach every window with
the same group number on the module's joined board and on any connected panel block of another type (a header strip above a desk
counts); panels that do not touch are separate. TEST is a simulated trip, once per press (nothing is held): **every
set-up alarm window on every connected board, whatever its group number, goes into alarm** (fast flash) and the board's horn sounds, as if its
alarm had come in. Then it clears like a real one: ACK (for the window's group) makes it steady and stops the horn once no window is left
unacknowledged, and RESET (for its group) takes the simulated trip away and puts the window out at once. RESET before ACK does nothing, as for a real
alarm. TEST reaches the same connected panel blocks, and the linked annunciator panels, as ACK and RESET. A window that is already in alarm,
acknowledged or ringing back for a real reason is left as it is. Plain indicators, and box tiles with no wording and no signal, are left alone; a
Silent window follows the sequence but makes no horn. A real alarm is never hidden by a test: if a window's real condition comes in while it is
steady under a test it flashes again with the horn, and after RESET it stays steady as the real alarm it is. The simulated trip is the window's own
memory (saved and loaded with its alarm state, `AlarmTest`; nothing is written for a window that is not under test) and stays on the annunciator:
a window has no output port, and the TEST button's own `test` output is still 1 only while the button is held down (the client also draws every
window flashing for as long as it is, so an indicator or an unlit lamp is seen to light). The CC panel peripheral's `getTile` shows `state` as
alarm or acked with `tested` true during a test, and `conditionMet` is always the real condition. Nothing outside the annunciator windows,
the horn and the bell acts because of TEST.

**Window mode** (alpha.66). Every window, each tile of a box and an old single window alike, has a **Mode**, set in the
editor's settings column under the condition and the reset mode (hover it for the explanation) or from CC (`setTileMode`):

| Mode | What the window does |
| --- | --- |
| **Alarm** (the default, and what every window was before) | The full ISA-18.1 sequence: fast flash and the horn on a new alarm, steady at ACK, ring-back (slow flash and the bell) when it clears, reset as its *Reset* says |
| **Silent** | The same flashing sequence, ACK and RESET, but this window never starts the horn or the ring-back bell. For windows that are often lit |
| **Indicator** | A plain ON/OFF light: steady while its condition is true, dark while it is false. No flashing, no horn, no bell and nothing to acknowledge: ACK, RESET and SILENCE do not touch it |

A Silent window and an Indicator are left out of the horn and bell logic entirely (`AnnunciatorData.sounds`, `AnnunciatorGroups`):
they never start, hold or restart either sound and do not count as unacknowledged, so the horn of a board stops at the ACK
of its last *Alarm* window even while a Silent one still flashes. Setting a sounding window to Silent or Indicator lets go of
the horn at once. An Indicator keeps no sequence state (its state is always `normal`; CC and the save carry only whether its
condition holds). TEST lights an Indicator like every window with wording, and a tile with no wording stays dark in every
mode. The mode is saved per window as `Mode`, and only when it is not Alarm, so saves from before the setting load unchanged
as Alarm; it travels with the other per-window settings in the block's full-state sync, so client and server agree. The
`alarmWindowFlash` option and its black corner marks belong to the alarm windows of the machine screens; panel windows never
carry those marks, an Indicator included. An old single window is edited as its own tile 0: its Mode is in the editor's
column and in CC, not in the wrench's settings screen.

**Linking a module to an annunciator panel that does not touch** (alpha.66). A control module, or a pushbutton whose role is
ACK or RESET, can be linked to an annunciator panel anywhere in the same dimension within the Networking Wrench's link range
(`linkRange`, 64 blocks by default): hold the Networking Wrench, **sneak and right-click the annunciator panel** (anywhere on
the block: a header, a header canopy or any panel block, on a part or on the bare face; the action bar says "Selected:
annunciator panel"), then **right-click the module or button**. The action bar says "Connected: control module → annunciator
panel (N alarm windows)". The link is to the panel block, and the panel blocks touching it come with it, exactly as they do
for a module that touches. From then on ACK, RESET, SILENCE and TEST reach that board as if it touched the module's own:
ACK and RESET for the module's group number, TEST trips every window of it, and the module's board and its linked boards
are **one set for the horn and the bell** (one horn; SILENCE quiets it). Boards that touch keep working as
before; a link only adds. A module holds up to 8 links; linking a panel it already reaches is refused, and so is one out of
range (the message gives the distance and the limit). **To remove a link**, sneak and right-click the module with the
Networking Wrench: its list of linked annunciator panels has a Remove button on each row. With the wrench in hand the links
of the part you look at are drawn as green lines and outlines; a link whose panel is gone is pink with a cross. A broken or
removed panel simply drops out (the stored link is dropped the next time the module is linked, or works again if a panel is
put back there); a panel in an unloaded chunk is skipped and nothing loads a chunk. Links are saved on the module (`AnnPanels`,
only when there is one) and sent to clients with the module's data. Display and alarm sequence only: a link changes nothing
in the plant (`BoardLinks`, `AnnunciatorGroups.linkedSet`, `AlarmLinkOps`).

**Distance fade of text.** Small printed text (annunciator legends, gauge numbers, captions) turns to speckle from across
a room. The panel renderer works out, once per component per frame, how tall a glyph is on the screen (`TextFade`: the
distance and the projection of the level pass); below 4.5 pixels of cap height the glyphs fade out, and by 2 pixels they
are gone and a soft strip in the text's colour, at most half opaque, stands in for the line (one quad, from the length of
the string; nothing is laid out per glyph). The blend is continuous, so there is no boundary to flicker at. The client
option `panelTextFade` (default on, in `bwr-visuals.toml`) turns it off.

The bar gauge keeps the proportions of the owner's CAD part (a case 5 by 20 cm with its tag plate above), so it is
centred in whichever size it has, with panel showing either side. Its white face is curved along its length, standing
3 cm proud at the middle; the scale, the colour bands, the numbers and the units are printed on the curve, and the
pointer rides it in the black channel. Each of its four bands has a colour code with three named choices beside it:
**Nominal** (white), **Caution** (yellow) and **Danger** (red); any other code still works, and a band saves its
colour as it always did. On the presets a nominal range is simply the white face between the bands.

Engraved text, captions and labels scale with their component. Components placed before this size change keep
the size they were placed at; a display's digit, character and segment counts follow its width, so an old
display shows fewer digits or characters than before.

#### Gauge text and tick size

Every gauge prints its numbers, units, labels and tick marks in proportion to itself (`GaugeScale`): a 1x3 bar
gauge is the 10x16 one scaled down, with numbers the same share of its face (they used to keep a least height of 0.15
cell, twice their share on a 1x3 gauge). A least size that stops something vanishing shrinks with the gauge below the
size its art was drawn for; at that size and above nothing changed. The wrench screen of the dial, the two edgewise
meters and the bar gauge has two sliders, **Text size** and **Tick size**, 50 % to 200 % in steps of 5, default
100 %. They multiply the printed text and the ticks' thickness and length (the baked General Power meters' printed graduations
too). Text only grows as far as it stays on the face and clear of its neighbours (a bar gauge's numbers also step
aside for longer ticks), so near 200 % some text stops growing. Each setting is saved with the component only when
it is not 100 %, and the server clamps it to the range. `GaugeScaleGuardTests` draws every gauge-like type at all its
sizes and fails if text or ticks grow relatively bigger on a small one, or text leaves the face or overlaps.

**Round dial labels.** The classic dial prints its units and its minimum and maximum inside the face at every size and
Text size: the units under the hub, the two end labels side by side under them in the gap of the scale (the bottom
90 degrees, the only part of the face the bands and ticks leave free). The text shrinks to the largest size at which
every corner of every piece stays inside the face (the guard test measures the face from the dial's own drawing), so
past about 110 % of the default a dial's text stops growing. The red OFF flag sits above the hub, clear of them.

**Captions.** The caption printed under a component is 0.26 cell per font pixel with a 0.5 cell gap and up to one
block of width at its design size and above, as it always was. A part smaller than the type's smallest ordinary size
(its design size: a dial's 12 cells, a bar gauge's 8) gets the caption scaled by `GaugeScale.captionFactor`, its smaller
side over the design size, size, gap and room together, so a 4x4 dial's caption is a third of a big dial's, not as tall
as the part.

**Bar gauge text.** The bar gauge's numbers and units letters were measured on a screenshot against the owner's reference
(references/gauges/owner-bar-gauge-text-proportions.png): as a share of the case's width, the game's numbers were 11 %
shorter and the units letters 17 % shorter, the font being lower than the picture's. The design caps are raised to 0.58
cm (numbers) and 0.50 cm (units) of the 5 cm case, a guard test holds them there at every size, and the Text size slider
range is unchanged.

### Looks: style and variant

Control switches, rotary selectors, key switches, pushbuttons, lamps, setpoint knobs and the three meter types
have a **Style** in the wrench screen: `classic` (the simple built-in look), `ge` (shown as General Power) and, for the three switch
types, `westinghouse` (shown as Westingapartment). Types with several models also have a second choice: the **Handle** (pistol grip, heavy
duty pistol; oval, knurled, lever, round notched, mini slimline; removable key, tumbler lock), the **Button**
(flush, extended, mushroom, guarded, illuminated), the **Lens** (round, round with plate, ET-16 dome, square) or
the **Pointer** (black, red). New components start as `ge` when the model ships and `classic` otherwise; saves
from before this feature load as `classic`. If a model file is missing the component simply draws `classic`.
Cap, lens and knob colours still work: a colour you set recolours the model, and the default colour leaves the
model's own. The control switch's target flag shows the plant state when its lamp inputs are wired, otherwise
the last operation. The colours are not a setting; what they mean is the switch's **Device** (a wrench setting, the first row):

| Device | Red lamp / flag | Green lamp / flag | Flag after the last turn | New switch's captions |
| --- | --- | --- | --- | --- |
| **Breaker / pump** (the default; a save from before is one) | **CLOSE**: breaker closed, on, running | **OPEN**: breaker open, off | red after the right turn, green after the left | red CLOSE, green OPEN |
| **Valve** (NSSS and water practice) | **OPEN**: valve open | **CLOSED**: valve closed | red after the left turn (it opens), green after the right | red OPEN, green CLOSED |

On every switch, whatever the Device, the right turn (clockwise, +1) CLOSES and raises the `close` output, and the left turn
(counterclockwise, -1) OPENS and raises `open`; a new switch's legends read **CLOSE** on the right and **OPEN** on the left. The lamp inputs
are the same for both: input 0 is the red lamp, input 1 the green one (on a valve switch wire red to "valve open" and green to "valve
closed"). The words in the table are engraved in white, uppercase, fixed: on the `classic` look's own two lenses, fitted to each lens, and
on the General Power and Westingapartment switches, which have no lamps, on their one target flag while it is red or green (nothing while
it is the neutral dark), fitted inside the flag's own outline. Both are drawn close up only, like all engraved text (within 24 blocks).
Changing the Device also changes a legend or lamp caption that still reads the old Device's default; captions you typed are kept, and
switches placed before keep the legends and captions they were saved with. The Device is saved as `Device` only when it is `valve`.
The big breaker-control switches read best at their larger 12x16 size.

### The linker

* **Sneak-right-click a plant device** (any block of it: a reactor controller, an MSIV, a pump...) to store
  it. The action bar says what was linked; a block that reports no signals is refused. Sneak-right-click the
  air to forget the device. The tooltip shows the stored device.
* **Right-click a component** (not sneaking) to open the binding screen. Choose a port (an *input* is a
  value the component displays, an *output* is a value a control produces), choose what to wire it to, and
  press Apply. Clear removes the wiring of the chosen port.
* **Hold the linker and look at a wired component:** every plant device it reads from is outlined in cyan
  and every device it commands in orange, through walls, so you can follow a run across the plant.
* A device can be bound only if it is **in the same dimension** and within `linkRange` blocks of the panel
  block (config `bwr-panels.toml`, default 64), loaded, and permitted for you (claims).

The wrench screen shows linker-made inputs read-only ("Plant position @ x, y, z", "Redstone", ...) and
saving it never unwires them; unwire with the linker.

### Redstone Converter (`bwr:redstone_converter`)

A small block that turns a panel switch or button into a redstone signal for vanilla and other mods' machinery. Placed against a block, it gives that block strength 15 (strong power, like a lever) from its facing side only while ON; nothing while OFF. It never powers a `bwr` block, and gives no strong power to a block that touches one.

Link with the Networking Wrench: right-click the converter, then right-click a driver on a panel (`ConverterLinkOps`, same range, permission and Unlink as other links; the links are ordinary `plant` sinks and sources on the converter's commands and signals). Drivers and what they do:

| Part | Effect |
|---|---|
| Control switch | right, clockwise (output `close`) sends `turn_on`, left (`open`) sends `turn_off`; NORMAL does nothing. A link made before the owner's rule of 2026-12-06 (right raised `open`) acts the other way round until it is made again. Lamps: red reads `on`, green reads `off`, filled only if empty |
| Toggle switch, key switch | `follow`: on while the switch is on |
| Push-turn switch | `follow` on its position: ARM on, AUTO off |
| Pushbutton | role on link: `turn_on`, `turn_off` or `toggle`; right-click again to change |

Commands: `turn_on`, `turn_off`, `toggle` (pulses), `follow` (boolean). Signals: `on`, `off`. Saved: `On` (only when on). Lamp sources the link filled are `plant` sources with `Auto: true`; Unlink removes them and the converter's commands, nothing else.

### The Networking Wrench

A second wiring tool beside the Panel Linker (the linker is unchanged and still works as above). It stores the
selected device in the same slot, so either tool makes exactly the same binding. **Line linking means the
Networking Wrench**: a direct plant binding (a plant signal into an input, a plant command out of an output).

* **Right-click a plant device** to select it: the action bar shows its name (see *Machine names*) and its signal
  count. Right-click it again, or sneak-right-click the air, to deselect. A block that reports no signals is refused.
* **Sneak-right-click a device** to open its **Networking screen**: the machine name and caption template, every
  signal with its live value, unit, quantity and how many components read it, every command and how many send it,
  and the components linked to it, each with an *Unlink* button. *Name linked components* copies the machine name
  to those components. Values refresh once a second while the screen is open; nothing is sent per tick.
* **Right-click a panel component** with a device selected to open the binding screen as the linker does, with the
  best fitting compatible signal already chosen (a lamp prefers an on/off signal, a gauge the first signal its
  Measures setting accepts): one click on Apply confirms. Nothing binds until you press Apply.
* **Lines, while the wrench is held** (drawn through walls, only from data your client already has):
  a signal-providing device under the crosshair gets a **white outline** (linkable) and the selected device
  stays **yellow** until you clear it. **Hovering a bound component** draws a line from its face to each device it reads
  (cyan) or commands (orange), together with the linker's outline of those devices. **Hovering a device** draws a
  line to every component of the loaded panels that is line-linked to it (at most 64 lines). Only line links get
  lines; a CC port binding gets none.
* **Shared lines.** When you hold the wrench and point at a device or component, players within
  `networkLineShareDistance` blocks (server config `bwr-panels.toml`, default 32, 0 shares nothing, never more than
  `linkRange`) see the same lines from their own loaded panels, a little fainter and tinted with your name colour, so one
  player can show the others how a board is wired. Each player can lower or switch off what they see with
  `networkLineViewDistance` (client config `bwr-visuals.toml`, default 32, 0 hides other players' lines); the smaller of
  the two values applies, and your own lines always draw up to `linkRange`. Only the target travels (one small packet
  when it changes, at most four a second); the lines are drawn from the receiver's own panel data.

Nothing here acts by itself: selecting, binding, naming and unlinking are each a click, and the same checks as the
linker apply (same dimension, `linkRange`, loaded, permitted).

### Machine names, captions and the name push

Every plant device can carry a **name**, its equipment tag (RHR-1, RHR-2, ...): up to 24 characters, typed on its
Networking screen or set from Lua with `setName(text)` (read with `getName()`). The name belongs to the machine as a
whole (every cell of a multiblock shares it), is saved with it only when it is not empty, and old saves have none. A
machine with no name is shown as its block name and position. Every device reports it as the `name` TEXT signal.

Components can print a **caption** under themselves (the *Caption* row of the wrench screen; saved only when not empty).
Two buttons fill captions from a machine name, both a player's click and never automatic:

* **Name linked components** on the machine's Networking screen sets the caption of every component, on the loaded
  panels within `linkRange` blocks, whose first **line link** names this machine.
* **Use machine name** in the Networking section of one component's wrench screen does the same for that component.

The caption comes from the machine's **template**, default `{name}`; `{signal}` is the label of the bound signal and
`{unit}` its unit, so `{name} {signal}` gives RHR-1 Valve position. A component bound to several machines takes its
caption from its first line link. Panels you may not edit are left alone and counted; the action bar reports how many
components were named; no sink fires and no signal changes. A machine with no name gives nothing to push.

**CC port bindings are never named.** On a CC wired network one name would reach every machine on that network, so
CC setups are named by hand (or by your own program).

### Gauge compatibility: Measures

Every gauge-like component (dial, edgewise meters, bar graph, segment displays) has a **Measures** setting: ANY (the
default: it takes any signal, exactly as before) or a quantity: LEVEL, PRESSURE, TEMPERATURE, RATE, FLOW, POWER, ENERGY,
POSITION, PERCENT, SPEED, CHEMISTRY, COUNT or DOSE_RATE (mSv/h, uSv/h, Sv/h: the area radiation monitor, see RADIATION.md). Each signal has a quantity worked out from its unit (SIGNALS.md): a signal
in in, m or mB is a LEVEL, psig a PRESSURE, MW, kW, W, FE/t or FE/s a POWER, and so on; a fraction or percent is a LEVEL only
when the signal key says level. A gauge that is not ANY lists only matching signals on the binding screen and the server
**refuses** any other: "This gauge measures LEVEL; mw now is POWER". The same check applies to a line link and to a CC
port. A save made before the setting existed may hold a mismatched binding: it still loads and works, the wrench screen
shows a yellow "Measures LEVEL, but wired to POWER" note, and nothing unbinds on its own.

### Gauge power units

A gauge wired to a POWER signal in W, kW, MW, FE/t or FE/s shows a **Power units** setting (Raw, W, kW, MW), and one wired
to stored energy (FE) offers Raw, kJ, MJ and never W. Picking a unit sets the **scale of the binding** (the same
`raw x scale + offset` as the Scale field, so it costs nothing at run time) and the Units text of the gauge. One FE is
`feToJoules` joules (server config `bwr-panels.toml`, default 2.5): a signal in FE per tick is 20 x 2.5 = 50 W per unit, so
100 FE/t reads 5.0 kW and 0.005 MW; one in FE per second is 2.5 W per unit, so 2000 FE/s reads 5.0 kW. An FE rate whose unit
does not say per tick or per second gets a Per tick / Per second selector. Min and Max are not changed by a unit: the screen
shows the range as it stands and what one unit of the source reads, and **Fit range** sets Min and Max from the signal
range converted the same way when you press Done. A custom Scale you typed is never overridden by a unit picked earlier.

### CC network bindings by port (CC:Tweaked only)

This is **not line linking**: it sets nothing up automatically, names nothing and draws no lines. A machine on a CC wired
network is reached by a **CC port**, a number from **0000 to 9999** that you set by hand on the machine's Networking screen
or with `setPort(n)` (read with `getPort()`; `setPort(10000)` and `setPort(-1)` are refused). The port is saved as one
number only when set; a machine with no port cannot be reached through CC.

On the panel side the binding screen has a **CC network** mode: type a port, press *Look up*, pick a signal of the machine
that answers there and press Apply. The panel joins a CC wired network when a wired modem or network cable touches any block of its joined wall (a block of the same joined panel can use the port); the
machines are the ones on that network (a modem next to them, right-clicked to connect). A port nobody answers on, or that
two machines share, reads **no signal** and says so ("Port 0042 is used by 2 machines"); nothing is guessed. Gauge
compatibility and power units apply in full; `linkRange` and the panel's dimension apply; an unloaded machine reads no
signal and sampling never loads a chunk.

Every machine peripheral also has `getName()`, `setName(text)`, `getPort()` and `setPort(n)`.

### Trim blocks: finishing a control room

Most of these are decoration with a collision shape that follows the model, no block entity and no ticking, so a
whole room of them costs only its model. The exceptions are the annunciator header strip, its canopy and the two
45 degree chamfer corners, which take components (below). Each has a facing like a panel (the operator's side: it
faces you when you place it). Crafted from panels and iron; see the recipes.

| Block | Use |
| --- | --- |
| End cap (flat, benchboard, console, rounded) | A 2 px cheek with the exact cross-section of its panel, closing the open end of a run. It goes in the block beside the last panel and takes its side from the panel it is placed against (sneak flips it) |
| Annunciator header strip, and with a canopy | A full block on top of a vertical board, flush with its face at the foot and leaning back 5 degrees: a plain painted board. **Takes components** on the leaning face: this is where the annunciator windows go (until alpha.63 it carried a painted box of windows that did nothing, hidden under whatever was mounted on it). The canopy has a projecting top hood over the top row of cells |
| Panel base cabinet | One block high, under a vertical board (or as a counter), with a dark recessed toe-kick |
| Panel foot apron | A low non-slip plate on the floor in front of benchboards and consoles |
| Panel toe-kick strip | A low dark skirting strip along a wall |
| Corner (vertical or benchboard; inside, outside, 45 degree) | Closes the corners of a U- or horseshoe-shaped room. The corner sits at the far left of its block as you look at it, so the four directions you can look give the four corners. A vertical *inside* corner is an L, the *45 degree* one fills the L with a diagonal, and the *outside* one is the post where two runs turn the outside of a corner. The benchboard corners are the valley, the hip and a diagonal facet. Only the two *45 degree* (chamfer) corners carry a mounting face |

#### Mounting on the angled trim

The header strip, the canopy and the two chamfer corners are panel blocks (the panel block entity, groups, claims, the
ghost, the wrench and the drops are all the panel's own). Their faces are not square to the block, so each is a panel
style of its own, and the 16 x 16 grid is laid on the face the model draws. A cell is 1/16 block wide along the
face, as everywhere, so a part is its real size on a chamfer too.

| Block | Style | Face | Joins |
| --- | --- | --- | --- |
| Header strip, canopy | `HEADER_TILT` | the leaning annunciator panel, 5 degrees back from the board face; a row is 1/cos 5 degrees long | sideways, strip and canopy together, to the operator's right and left. **One row**: the next block up is 0.0875 further back, which is not on the block grid (as the console), so a strip never grows upward. The canopy's hood takes the top row of cells |
| Vertical chamfer | `CHAMFER_VERTICAL` | the diagonal facet filling the inside corner of two vertical boards, 0.71 block wide, normal toward the operator's right-front; **11 of the 16 columns** are on it | **up and down** into a taller facet; never sideways (the facet of the next block along is not on its plane). A part wider than 11 cells does not fit |
| Bench chamfer | `CHAMFER_BENCH` | the triangle (1.41 block along its top, a block tall) that fills the inside corner of two benchboards, normal pointing up and toward the operator's right-front; only the cells wholly on the triangle are usable | nothing: a group of one |

Looking at a diagonal face works as on any other: the cell under the crosshair, the green or red ghost and the wrench
outline all come from the face's own plane. A placed block that had no block entity (a world saved before) gets one
when its chunk loads.

The panel bodies are modelled in Blender (`art/models/control_panel_trim/`): the mounting face is exactly where it
was, and the detail is behind it (module seams on the face, service-door backs, bevelled back edges, a dark
recessed toe-kick at the foot of the benchboard and console backs, a console front lip).

### Control desks (1 m and 2 m)

Two small desks from the owner's Fusion models (`Control Desk 1m.obj`, `Control Desk.obj`, modelled in centimetres: one block is
one metre): a level **operating top**, 0.75 m high (the height of the operator desks), 1 m wide and 0.625 m deep, behind it a riser up to a narrow
shelf along the back (1.10 m high), and under the top a knee space: the top overhangs it, with a thin lip at its front edge, and the knee
front falls back from the underside to the floor. The desk stands against the back of its block, so the front quarter of the block is free.
The shape is the owner's, with three changes: their top is 0.40 m, so the part below the top is stretched to 0.75 m; and since alpha.60, at the
owner's request ("make the back of it about 2 times taller and make it overhang out a little bit, where your legs would be, so you have
more usable space"), the riser and shelf stand 0.35 m above the top instead of their 0.175 m (the back reaches 0.10 into the block above, as a
fence does), and the top reaches 0.25 m further out over the knee space (front edge 0.75 from the back of the block instead of 0.5; a
1/16 block lip under it; the knee front is still their sloped line, cut off by the underside). It is drawn plain on purpose, so you mount what
you like on it. The mounting face is the top, a level plane with the normal straight up: **16 columns by 10 rows** of the usual 1/16
block cells, row 0 at the back (the foot of the riser), rows running toward the operator (a part keeps its real size, as everywhere: a
dial 4 x 4 fits, a 12 x 12 gauge does not). The cells that are not on the top (rows 10 to 15, the air in front of the desk) take nothing.

| | before alpha.60 | since alpha.60 |
| --- | --- | --- |
| top (`DESK_TOP`) | 0.75 up | 0.75 up |
| back of the top, row 0 (`DESK_FACE_BACK`) | 0.125 from the back | 0.125 from the back |
| front edge of the top (`DESK_FRONT`) | 0.5 | 0.75 (overhang, 1/16 lip under it) |
| grid (`DESK_ROWS`) | 16 x 6 | 16 x 10 |
| shelf along the back (`DESK_BACK_HEIGHT`) | 0.925 up (0.175 above the top) | 1.10 up (0.35 above the top) |
| knee front | from the front edge (0.5, 0.75) to (0.2, 0) | the same line, from the underside (0.475, 0.6875) to (0.2, 0) |

The **riser stays plain**, not a second mounting face: a panel block has exactly one mounting frame (one cell grid, one set of claims and
one group per block), so a riser board would need a second grid in every desk block entity, claim and group, and it would sit on the
same 16 columns as the top. Mount the indicators you want up high on a vertical board or a back panel behind the desk instead.

| Block | Item | Size | Style |
| --- | --- | --- | --- |
| Control Panel (Desk, 1 m) | `bwr:control_panel_desk` | 1 x 1 x 1, one block | `DESK` |
| Control Panel (Desk, 2 m) | `bwr:control_panel_desk_wide` | 2 x 1 x 1, two blocks | `DESK`, both blocks |
| Control Panel (Desk, 45 Degree Single Corner, Inside) | `bwr:control_panel_desk_corner_inside` | 2 x 1 x 2, four blocks | `DESK_CORNER_INSIDE`, the core block |
| Control Panel (Desk, 45 Degree Single Corner, Outside) | `bwr:control_panel_desk_corner_outside` | 2 x 1 x 2, four blocks | `DESK_CORNER_OUTSIDE`, the core block |
| Control Panel (Desk, 45 Degree Run, Inside / Outside Bend A, Unit, Bend B) | `bwr:control_panel_desk_run_<inside\|outside>_<bend_a\|unit\|bend_b>` | 2 / 3 / 2 blocks each | `DESK_RUN`, the core of each unit |
| Control Panel (Tall Panel, 45 Degree Run, Inside / Outside Bend A, Unit, Bend B) | `bwr:control_panel_tall_run_<inside\|outside>_<bend_a\|unit\|bend_b>` | 5 / 9 / 8 (inside), 8 / 9 / 5 (outside), 4 blocks high | `RUN_BENCH`, `RUN_VERTICAL`, `RUN_HEADER`: four cores per unit |

* **Joining.** Desks of the `DESK` style and one facing join sideways, to the operator's right and left, into one face: a 1 m desk,
  a 2 m desk and another 1 m desk are one run 64 cells wide, and a part can span the seams. A desk is a single row (nothing joins in
  front of or behind it) and joins nothing but desks.
* **The 2 m desk** is placed by one item, from the block you click: that block is the desk's right half (as the operator sees it) and
  the second block goes to the operator's left, like the supervisor desk. Both blocks are panel blocks; if the second is in the way,
  nothing is placed. Breaking either half removes the desk with one drop (the right half's loot), and every mounted part drops as on
  any panel. A desk that loses a half some other way falls apart and gives its item back.
* **Finishes.** The whole desk takes the finish (the top and the riser are the paint, the shelf and the ends the bezel, the back the
  service door texture); only the dark sloped front and the floor keep their colour. The wrench cycles the finish of both halves of a
  2 m desk together.
* **Recipes.** 1 m desk: a console over a vertical board over an iron ingot (the frame). 2 m desk: two 1 m desks with an iron
  ingot between them as the joining bar. Full table under "Control-room recipes" below.
* **Saves.** The remodel moved nothing that was mounted: the rows count from the riser, which did not move, so rows 0 to 5 are where
  they were and the four new rows 6 to 9 are the overhang in front of them. A desk from an older save loads with every part on the same
  cells, in the same place (`ControlDeskTests.aDeskSavedBeforeTheOverhangLoadsWithEveryPartWhereItWas` loads a 1 m and a 2 m desk saved in
  the old form). No block, state or saved value changed.

### 45 degree corners and runs

**The single corner** (`control_panel_desk_corner_inside` and `_outside`) is the one-item way to turn a desk run through two 45 degree bends:
four blocks, placed by one item (2 x 2, the footprint going to the operator's left from the block you click and, for an inside corner,
toward the operator, for an outside one, away). Inside: the console wraps around the operator (the U); outside: it wraps away. The
straight run joins at the edge of the footprint with no seam. Its angled top is one 16 x 10 face (1.0 m x 0.625 m turned 45 degrees), its own
group (it does not merge with the desks, and a part cannot span from a desk onto it). Three 1 m desks and an iron ingot make an inside
corner, an outside corner takes a nugget as well (two steel ingots, and two steel nuggets, with Mekanism). If any block is in the way,
nothing is placed; break any block and the whole corner goes with one drop.

**Runs built one piece at a time.** For a longer 45 degree section, or a tall panel, build the run from pieces: **bend A**, any number of
**units**, **bend B**. Each piece has an inside and an outside item (the console wraps around the operator, or away), and there are two
families, the **desk** and the **tall panel** (the bench, two vertical boards and the leaning header strip, four blocks high).

* **How to build.** Place bend A against the end of a straight desk (or benchboard) run: it takes the run's facing, and the hand from the side
  of the end block that is free. Then right-click any block of it with a unit: the unit snaps to its open end, exactly in line, with the same
  facing and hand; another unit against that one, and so on, one at a time. Finish with bend B against the last unit and continue with the straight
  blocks of the second run (they turn 90 degrees from the first). Bend A is the bend whose straight run arrives along the console's length; bend
  B is the one for the second run, which leaves across it. Either end can start: bend B placed against a straight run takes its facing from it too.
  A piece placed on its own faces you; sneak and it is the mirror image (the other hand). Whole or not at all: if any block is in the way,
  nothing is placed. Breaking any block of a piece removes that piece with one drop and its parts; the rest of the run stays.
* **Every unit carries parts.** A desk unit has one 16 x 10 face (the level top, turned 45 degrees); a tall panel unit has four 16 x 16 faces,
  one per row (the bench's 45 degree face, two vertical boards and the header, which leans back 5 degrees), at **the same angles as the straight
  panel**, with the faces of the rows stacked on one line. Right-click with a part to place it, aim at it, operate it, wire it with the linker
  or the Networking Wrench, like on any panel; aim at any block of the run and the click finds the face under the crosshair. **Each face is its own
  group** (a unit is 1.414 m long, a face 1.0 m wide: 0.41 m of plain surface between, and a part cannot span from one face to the next); the
  bends carry no parts.
* **Flat sides.** A tall panel run meets the straight benchboard run at the mitre with the plain profile of the straight panel, no lip; the older
  `control_panel_corner_bench_*` blocks are unchanged. A hard 90 degree inside corner of two tall runs is filled by the angled section.
* **Finish and recipes.** The wrench paints a whole piece. Grid recipes, each with a Mekanism twin: a desk bend A is a desk and a nugget, bend B
  a desk and an iron ingot, a unit two desks and a nugget (the outside piece takes an extra nugget); the tall pieces take a benchboard and one
  vertical board (bends) or three (unit) in place of the desks. Full table under "Control-room recipes" below.
* The benchboard also has its older corner pieces (the corner pieces under "Trim blocks").

### Control-room recipes

Every panel, trim and furniture recipe, with its cost in **iron ingots per item made** (a vertical board V is 2 ingots and a
quarter of a lime dye; a nugget counts a ninth; glass and dyes are listed apart). Cost grows with the piece: a bench or console
board is three vertical boards, a 1 m desk a console plus a board plus a frame ingot, a 2 m desk two desks plus a bar, the
six-block duplex column a bench, two boards, a header strip and a slab ingot. **The pieces with iron in their recipe (the vertical
board, the console, the desks, the corners, plinths, header canopy and vent, the end cap, the duplex, the cabinets, the stand and the
wall displays) are made at the Fabrication Desk, not in the grid** (FABRICATION-DESK.md): the table below is their cost without
Mekanism, now a list of materials at the desk, and FABRICATION-DESK.md has their cost with Mekanism too. The back, the benchboard, the
flat, bench and console end caps, the header strip, the inside corners and the mimic bands are still grid recipes and the same
with and without Mekanism. `tools-audit-recipes.py` fails on two recipes with the same ingredient pattern and on circular
dependencies; `ControlRoomRecipeTests` checks each desk and each of these pieces through the recipe manager.

| Item | Recipe | Makes | Iron |
|---|---|---|---|
| Vertical board | 8 iron ingots around a lime dye | 4 | 2 |
| Back panel | 4 vertical boards (2 x 2) | 4 | 2 |
| Benchboard | 3 vertical boards (L) | 1 | 6 |
| Console | 2 vertical boards over 2 iron ingots | 1 | 6 |
| **Desk, 1 m** | console over vertical board over iron ingot | 1 | 9 |
| **Desk, 2 m** | desk, iron ingot, desk (a row) | 1 | 19 |
| **Duplex column** | header strip and iron ingot over two vertical boards over a benchboard | 1 | 13 + 1 glass pane |
| Header strip | 2 glass panes over 2 vertical boards | 2 | 2 + 1 glass pane |
| Header canopy | header strip + iron ingot (shapeless) | 1 | 3 + 1 glass pane |
| Header vent | vertical board + 2 iron bars + iron ingot (shapeless) | 2 | 1.5 + bars |
| End cap: flat / bench / console | 1 vertical board / benchboard / console (shapeless) | 4 | 0.5 / 1.5 / 1.5 |
| End cap: round | vertical board + iron nugget (shapeless) | 4 | 0.5 |
| Plinth: kick / apron / base | 3 ingots in a row / ingot, board, ingot in a row / ingot, board, ingot in a column | 6 / 2 / 2 | 0.5 / 2 / 2 |
| Corner, vertical: inside / outside / chamfer | 2 boards / board + ingot / 2 boards + nugget (shapeless) | 2 | 2 / 1.5 / 2 |
| Corner, bench: inside / outside / chamfer | 2 benchboards / benchboard + ingot / 2 benchboards + nugget (shapeless) | 2 | 6 / 3.5 / 6 |
| 45 degree single corner: inside / outside | 3 desks + iron ingot / + iron ingot and nugget (shapeless) | 1 | 28 / 28.1 |
| Desk run, bend A: inside / outside | desk + nugget / + 2 nuggets (shapeless) | 1 | 9.1 / 9.2 |
| Desk run, bend B: inside / outside | desk + iron ingot / + ingot and nugget (shapeless) | 1 | 10 / 10.1 |
| Desk run, unit: inside / outside | 2 desks + nugget / + 2 nuggets (shapeless) | 1 | 18.1 / 18.2 |
| Tall run, bend A: inside / outside | benchboard + vertical board + nugget / + 2 nuggets (shapeless) | 1 | 8.1 / 8.2 |
| Tall run, bend B: inside / outside | benchboard + vertical board + iron ingot / + ingot and nugget (shapeless) | 1 | 9 / 9.1 |
| Tall run, unit: inside / outside | benchboard + 3 vertical boards + nugget / + 2 nuggets (shapeless) | 1 | 12.1 / 12.2 |
| Operator desk | 5 iron ingots and a stick (three over iron, stick, iron; the plain three-over-two-legs shape is the vanilla iron helmet) | 2 | 2.5 |
| Operator desk: round end / L corner | operator desk + iron nugget / + iron ingot (shapeless) | 1 | 2.6 / 3.5 |
| **Supervisor desk** | 2 operator desks over 2 iron ingots | 1 | 7 (two blocks) |
| Relay cabinet / plain back | 7 or 8 ingots around an iron door and redstone / redstone | 1 | 9 / 8 |
| Mimic band: cream / black | vertical board + bone meal / black dye (shapeless) | 1 | 2 + dye |
| Wall display, 2 x 2 | 8 iron ingots around a black glass pane | 1 | 8 + 1 pane |
| Wall display, 3 x 2 | 3 ingots over a row of pane, display, pane | 1 | 11 + 3 panes |
| Control stand | glass pane over vertical board over iron ingot | 1 | 3 + 1 glass pane |

## 2. What a port can be wired to

Every component has numbered **inputs** (it displays them) or **outputs** (a control produces them). **An
input has exactly one source; an output can fan out to up to 8 sinks.**

### Input sources

| Source | Reads | Notes |
| --- | --- | --- |
| Plant signal | One signal of the linked device, e.g. the reactor's `pressure` | Sampled on the server at most every `sampleTicks` ticks (default 2); only changes are sent to clients, batched per chunk and tick. An unloaded or removed device, or a signal with no value, reads **no signal**. Never loads a chunk |
| Component | An output of another component **in the same group** | Pushed the moment the control changes, no polling. Follows the component by id, so renaming labels does not break it. Removing the control gives no signal |
| Redstone | Signal strength 0 to 15 at the **back face** of the panel block that holds the anchor | Read like a repeater reads its input |
| CC | A value a program sets with `set` | Shows **awaiting CC** (no signal) until the first set; the value is saved |
| Constant / none | Wrench screen | A fixed number, or no signal |

A panel is sampled only while it has a plant or redstone input; a panel with none costs nothing per tick.

### Output sinks

| Sink | Does | Notes |
| --- | --- | --- |
| Plant command | Sends `output x scale` to a command of the linked device, e.g. the MSIV's `open` | The same code as the device's CC setter, so power, interlocks and `computerControlled` behave identically. A PULSE command (scram) fires only for a non-zero value, so a pushbutton acts on press, not release. Mode *momentary* sends a fixed value on a rise instead (see below) |
| Redstone | Emits `round(output x scale)` clamped to 0 to 15 from the **back face** | The strongest of the block's redstone sinks wins. Neighbours update like a repeater's (the block behind it is strongly powered) |
| CC event | `bwr_panel_input(name, label, value, port)` | Always on: every operated output raises it once for every computer attached to the group. Not stored per output |

A command fires only when a control's output **changes because someone operated it** (or, for the interlock relay of
section 6.7, because the relay's own trip transition says so: the one change to this rule). Loading a world,
re-sampling, rebinding or resyncing never fires a sink. Setting the same value again fires nothing.

**MSIV note.** Commanding an unpowered MSIV open records the demand, exactly as CC's `open()` does; the valve
opens when power returns. The wiring reports that it cannot move yet; the demand stands.

### Momentary sinks

A plant command sink has a mode. **Follow** (the default for existing bindings) sends `output x scale` on
every change. **Momentary** sends one fixed value when the output becomes non-zero and nothing when it
returns to zero. Use it for controls that spring back or are pressed and released: a spring-return control
switch goes OPEN = 1 then back to 0, so a follow sink on the MSIV's `open` would open the valve and shut it
again on release. Real breaker control switches are momentary and the equipment seals in; a momentary sink does
the same. A pushbutton can start or stop a pump the same way (one button momentary 1, another momentary 0).

The binding screen shows a mode button and a "send value" field for plant outputs, and defaults to
momentary when you bind a control switch's `open` (sends 1) or `close` (sends 0) output, or a pushbutton's
output (sends 1), to a BOOLEAN or LEVEL command. The value must lie within the command's range. You can
switch back to follow. Momentary sinks, like all sinks, fire only on an operated change, never on load,
resample or rebind. Redstone sinks have no mode.

### Scale and offset on plant inputs

A **plant signal** input has a linear transform, `shown = raw x scale + offset` (defaults 1 and 0), set with
the Scale and Offset fields of the binding screen when the mode is *Plant*. Two presets sit under the fields:
*Raw (x1)* and *Fraction to % (x100)*. The scale must be finite and non-zero (at most 1,000,000 in size) and
the offset finite (same bound); the server refuses anything else. No signal stays no signal: a removed or
unloaded device still reads dashes, never `offset`. Use it where a display or gauge should show a signal in
other units or a 0 to 1 fraction as a percentage:

* MSIV `position` is 0 to 1. Scale 100 makes a 7-segment with format `{0:3.0f}` read `100` when open and `0`
  when closed (without the scale it reads `1.00` / `0.00`).
* Reactor `pressure` in psig on a gauge ranged in MPa: scale 0.00689476.
* A kg/s signal shown in t/h: scale 3.6. Celsius to kelvin: offset 273.15.

The transform is applied where the plant signal is read, so everything downstream (the display format, a
gauge's range, an annunciator's setpoint) sees the transformed number. It is saved on the binding only when it
is not the identity, so older worlds load and save unchanged. Component, redstone and CC inputs have no
transform. The wrench screen shows a scaled binding as "Plant key @ x, y, z (xS + O)".

### Scale (sinks)

A sink has a scale factor, default 1 (redstone defaults to 15 in the screen). Use it to match ranges: a 0 to
100 percent knob driving a 0 to 1 demand needs scale 0.01; a 0/1 switch driving redstone needs scale 15.

## 2b. Core displays: the full core display and the rod select matrix

Two components show the whole core, one rod and one LPRM string at a time, from **one binding to the reactor
controller**. You never wire a port per rod: the component reads the bound reactor itself (all the rods, their
flags, the selected rod and the LPRM strings) in one snapshot on every panel sample and sends it to clients as one
content patch only when something changed. Neither acts on the plant by itself.

| Component | What it is |
| --- | --- |
| **Full core display** (`full_core_display`) | A read-only picture of the core, in one of two styles chosen in the wrench screen (`Display style`): `columbia` (a lamp matrix) or `browns_ferry` (digital modules) |
| **Rod select matrix** (`rod_select_matrix`) | One square illuminated pushbutton per rod in core layout. Pressing one selects that rod; the selected rod's button lights white |

### Placing and binding one

1. Build a vertical or benchboard group big enough (at the default tile size a 185-rod core is **96 x 96 cells, 6 x 6
   blocks** as a Columbia display and 51 x 51 as a matrix). Cycle the item to the size you want (right-click air) and
   place it on the group like any component. It may cover up to 8 x 8 blocks (128 x 128 cells).
2. Sneak-right-click the **reactor controller** with the linker, then right-click the display with the linker, choose
   the input `Reactor`, mode *Plant*, and any signal (`formed` is the natural one: the binding only says *which*
   reactor), Apply.
3. The layout comes from the core: its rod lattice, its numbering in the `XX-YY` rod coordinate convention and its LPRM strings.
   A smaller or compact core draws a smaller picture centred in the component.

**Size and `tile_cells`.** The wrench screen has `Tile size (cells)` from 2 to 6. A new component starts at the
largest size at which a full 185-rod core fits the 8-block span (128 cells) with its margins and caption: 4 for the
Columbia display, 3 for Browns Ferry, 6 for the rod select matrix. A smaller footprint gets the largest of those
that it holds (never below 3, the old default), changing the look moves a size that is only the old look's default to
the new one's, and a size the player chose, and any saved component (one saved without the key loads as 3), keeps
what it has. Columbia is 2 tiles a rod
plus one tile of margin: `(2 x rods across + 2) x tile_cells` (96 at 15 rods across and 3 cells; 128 at 4 cells; the
largest core, 21 across, needs 2 cells to fit 8 blocks). Browns Ferry is a module of 2 x 1.6 tiles per rod plus a
strip of 1.4 tiles in each LPRM gap and the margins for the numbers (about 127 x 77 cells for 185 rods at 3). A
matrix is `(rods across + 2) x tile_cells`. **If the drawing would not fit the component, the linker refuses the
binding and the wrench refuses the setting**, with a message that names the size needed and the component's size
("This core needs 96 x 96 cells (6 x 6 blocks) at this tile size; the component is 64 x 64 ..."). A component that
is already bound when its reactor is rebuilt larger shows `NEEDS 96 x 96` instead of a picture. Binding the input to
a device that is not a reactor controller is refused too.

**Labels.** The wrench screen of both components has `Caption above` (for example `FULL CORE DISPLAY` or
`ROD SELECT`, drawn in the margin above the picture; CC `setText` sets it) and `Rod coordinate legends` (on by
default: the `18-31` on tiles, modules and buttons). The display also has `Edge row and column numbers`: automatic
(on for Browns Ferry, off for Columbia), on, or off; on in Columbia style prints the row numbers and column numbers
in the margin of the backplate. The rod coordinates and the LPRM string labels themselves always come from the core.

**Unbound, unformed, unloaded.** An unbound display draws a dark 185-rod reference layout (the frame and dark tiles) so
you can see what you placed. With the binding removed, the reactor unformed or its chunk unloaded every lamp goes dark
and the tiles stay; nothing ever lights from a stale reading.

### Columbia style

Every rod is a 2 x 2 block of square tiles, each tile split into an upper and a lower legend half that light on their
own:

| Tile | Upper half | Lower half |
| --- | --- | --- |
| A | rod coordinate, e.g. `18-31` (lights **white** when the rod is selected) | `DRIFT` (amber) |
| B | `FULL IN` (white) | `FULL OUT` (red) |
| C | `ACCUM` (amber: accumulator trouble) | `SCRAM` (blue) |
| D | blank, black, never lit | |

The blocks are mirrored so the blank D tiles of four neighbouring rods meet in a 2 x 2 black cluster, and a small yellow
dot marks the middle of each cluster, which is where an LPRM string stands. The mirroring follows the strings of the
bound core (a core with none uses plain parity: an even column reads A B over C D, its neighbour B A over D C), and
there is a dot only where there is a string. The backplate is the union of the rod blocks grown by one tile.

### Browns Ferry style

Each rod module has a **two digit position readout** (00 to 48; green `00` fully in, red `48` fully out, amber between)
and under it a small lamp cluster: ACCUM and SCRAM in the left column, SELECT (which carries the rod coordinate) and
DRIFT in the right, with FULL IN and FULL OUT as small lamps flanking the digits. Between module columns stand the
**LPRM strips**: four lamps, level D at the top and A at the bottom as on the real display, with the string coordinate
below (`08-49`). A level lamp is lit white while the chamber is in range, amber for upscale, blue when bypassed, red
when failed, and dark for downscale or an unformed core. The coordinates run along the left (rows 03 ... 59) and the
bottom (columns 02 ... 58) with black lines to the modules. The style draws no backplate: the board's own colour shows.
The mod does not model SRM or IRM detectors by position, so the `SRM-A` and `IRM-C` labels of the real board are not drawn.

Thresholds (wrench screen): `Accumulator trouble below` (default 0.9 of a full charge) and the LPRM `downscale below`
(5 percent) and `upscale above` (110 percent). They are gameplay defaults: the core has no notion of a low accumulator,
and no source for exact alarm values was found.

### Selecting and moving rods from a benchboard

The matrix has one output, `rod`, whose value is the number of the rod last pressed. Bind it with the linker to the
reactor's `select_rod` command in **follow** mode (the default for this output): every press sends the rod number,
including a press of the rod that is already selected. The rod motion controls are ordinary panel components: wire
pushbuttons (the `guarded_yellow` button variant is the large yellow one under a clear guard) to the reactor's
`selected_rod_insert` and `selected_rod_withdraw` (one notch a press; PULSE commands, so they act on press) and
`selected_rod_insert_continuous` / `selected_rod_withdraw_continuous` (held: the sink must be *follow* so the release
sends 0; the linker defaults these two to follow). They move the selected rod only, through the same drive network
and with the same CRD power and water rules as `rod_<n>_position`. Details and CC calls are in `SIGNALS.md`.
A held button lets go by itself a second and a half after the player's last press (the client repeats the press while the key
is down), when its panel's chunk unloads and when the block is removed, so a player who drops off the network, or whose panel
unloads while the reactor stays loaded, never leaves a rod running. The selection itself is reactor state: it survives a rejoin.

**There are no rod blocks, no sequence control and no worth minimiser.** RWM, RSCS and RBM are protection logic and
the mod never provides them; build them from the signals with CC or relays if you want them.

## 2c. Paperless recorder (Yokogawa DX1000 and DX2000)

`paperless_recorder` is a multi channel recorder with the look and the keys of a Yokogawa DX1000 or DX2000. Put any plant
signal on any channel with the linker (a plant signal, a component, redstone, CC or a constant) and give each channel its own
tag, unit, span, colour and up to four alarms. **It records and indicates only: alarms drive nothing, it has no outputs, and
the one thing a player does to an alarm is acknowledge it.**

| | DX1000 | DX2000 |
| --- | --- | --- |
| Footprint (cells, square) | 12, **16** (one block, default), 20, 24 | 32 (two blocks, default), 40, 48: always twice a DX1000 |
| Channels | 2, 4, 6 or 12 | 4, 8, 10, 20, 30, 40 or 48 |
| Groups | 10 of up to 6 channels | 36 of up to 10 |
| Screen | 320 x 240 | 640 x 480 |
| Extra screens | | four-panel (MIX, all trend, all digital, all bar) and the circular trend |

A new recorder is a DX1000 at one block and a DX2000 at 2 x 2 (right-click air with the item cycles the size; the make follows the size, 32 cells and up is a DX2000); the make and the
channel count are set on the setup screen. One input port per channel (`ch01` ... `ch48`); the binding screen pages its port
selector twelve at a time when a recorder has more.

**Screens** (DISP/ENTER opens the display selection menu): trend (horizontal, vertical or wide; 30 dots to a division, every dot the
minimum and maximum of its time, trend intervals 5 s to 10 h per division, trip lines, messages), digital, bar, overview (a tile
per channel, coloured by its most urgent alarm), alarm summary (the last 200 alarm events) and, on the DX2000, the four-panel
and circular displays. The status bar shows the group, the in-game date and time (or the real clock, a setting), the history held
and the alarm icon (flashing red while an alarm is unacknowledged, flashing green when they have cleared but not been acknowledged).
The background is white or black.

**Keys** are the model's own parts and are clicked on the face: DISP/ENTER and the arrows (up and down move in the menu; outside it
left and right change the group and up and down step trend, digital and bar), FUNC (soft keys: alarm ACK, message 1 to 10, free
message, START, STOP; the last soft key pages), START and STOP (memory sampling: while stopped no dot is closed and nothing is
logged, the alarms still indicate), ESC, MENU (the setup screen), USER and the favourite key (a click and nothing else). The DX2000's
key-panel cover hides the soft keys and every key but DISP/ENTER and the arrows while it is closed; its tab opens and closes it
(saved with the component). The menu and the FUNC strip are client side: each player sees their own.

**Alarms** are H, L, T and t (delayed, seconds), R and r (rate of rise and fall over 1 to 32 scans of one second), each with a
hysteresis, a level (1 to 4) and a colour, and may be hidden (not indicated, not logged). With hold indication (the default) an
alarm flashes until it is acknowledged; a cleared one flashes green until it is. ACK is FUNC then the alarm ACK soft key, or a panel
pushbutton with the `ack` role and the same group number as the recorder's `AckGroup` (default 1). A signal with no value holds an
alarm's state and shows `-----`; beyond 105 percent of the span a value reads `+Over` or `-Over`.

**Setup screen** (the MENU key or the wrench): tabs Channels (a paged list; click one to edit it), Alarms, Groups, Display and
Messages. It sends the ordinary configure packet, which the server validates per setting and accepts only from a player holding the
panel wrench; without one the screen says so. The settings are flattened keys (`Ch03Tag`, `Ch03Al2Type`, `G01C4`) and only
non-default ones are saved, so old saves load unchanged.

Sampling rides the panel sampler (no ticker of its own): a recorder with anything bound is sampled every `sampleTicks`. The
history (360 dots a channel), the alarm states and the log are saved; the server records, clients are sent small patches and never
bucket on their own. Cost: the screen is one texture per recorder, repainted only when a dot closes, once a second for the values and
on a blink or a key, never per frame; see TESTING.md.

## 2d. Mimic tape: flow lines and arrows on the board

Real control boards carry mimic buses, flow paths of coloured tape on the face that run behind and between the switches and
lamps, with arrows for the direction of flow and dots at junctions. The **mimic tape** (`bwr:mimic_tape`, a stack of tape from a
cheap shapeless recipe: paper, blue dye, an iron nugget) draws them. It is separate from the `mimic_line` pieces and the
`mimic_symbol` valves, pumps and tanks, which stay as they are and mix with it freely.

A path is **not a component**. It reserves no cells, so a component can be placed over it (it draws on the face just above the
paint and below every component), and it can run across several panel blocks of the wall. It is **indication only**: it has no
outputs and drives nothing, and a bound path only changes its own colour.

### Drawing

Hold the tape and look at a panel face. The ghost marker shows the grid point the next click takes (points snap to the 16 per block
cell grid); the points and lines drawn so far show live.

* **Right-click** a face to add a point; each new point makes a segment from the previous one. Segments are **orthogonal** (along
  whichever axis the cursor is farther from the last point). **Sneak** for free angles: a segment within 8 degrees of an axis or of a
  45 degree diagonal snaps to it, anything else is kept as clicked.
* **Right-click the air**, a block that is not a panel, or **sneak-click the last point** to finish the path. A path of one point is
  dropped. Using the tape on **another plane** (another facing, another board type or slope, another wall) also finishes it; that click
  starts nothing.
* A path may run across **coplanar** panel blocks: the blocks of the group (same type and facing, neighbours in the wall; a benchboard
  wall continues down the slope). It never crosses to a non-coplanar board and every point, and every segment between points, must lie
  over a loaded block of the group (a hole in the wall stops it). It never loads a chunk. A path that crosses blocks is stored as a copy
  in each block it touches, in that block's own cell space, under one shared path id: erasing, restyling or binding one piece updates
  them all (in the loaded blocks).
* **At most 64 points to a path and 128 paths touching a panel block**; over a limit the server refuses with a message and changes
  nothing.
* **Cost:** one tape per 32 cells of path length (measured on the board, at least one), taken when the path is finished; creative mode
  costs nothing. Short of tape, the path stays in the stack so it can be finished once there is enough. The half drawn path is stored on
  the tape stack itself.

### Modes

**Hold the mode key (Right Shift by default) and scroll** with the tape switches **draw**, **erase** and **edit** (the tooltip and the action bar name the mode; switching
drops a half drawn path). **Erase** removes the path under the cursor (all its pieces). **Edit** works like editing a draw.io
connector: **click a waypoint** (a clicked point; they show as white dots on the outlined path) to pick it up and **click again** where
it should go (it may move into a neighbouring block of the wall); **sneak-click a waypoint** to remove it, **sneak-click the line** to
add one where the cursor is; a plain click on the line elsewhere opens the style screen. A moved path keeps its style and binding; a
move that would stack two waypoints, or leave the board, is refused and changes nothing. The panel
**wrench** opens the same screen on any path that has no component over the cursor, and the panel **linker** opens the binding screen.
In erase and edit the path under the cursor is outlined in red or cyan.

### Style (per path)

| Setting | Values |
| --- | --- |
| Colour | the control room palette (red, green, white, amber, blue and the default blue) or `#RRGGBB` |
| Width | 1, 2 (default), 3 or 4 cells |
| Line | solid or dashed |
| Route | **straight** between the clicked points, or **elbow**: two right-angle turns between each pair of points (draw.io's orthogonal connector) |
| Corners | **sharp**, **rounded** (each corner a round fillet of the corner radius) or **curved** (one smooth curve through all the points) |
| Corner radius | 1 to 8 cells, for rounded corners (default 3) |
| Start and end | plain, **arrow** or **dot**; the default is an arrow at the end |
| Arrow size | automatic (follows the width) or 1 to 8 cells long |
| Arrow colour | the line's colour (leave blank) or its own `#RRGGBB` |
| Flow arrows | off, or an arrowhead every 8, 16 or 32 cells along the path; they point along the path, round curves too |
| Lit above | for a bound path: the level of the signal above which it is lit (default 0) |

**Junctions** are automatic: a dot is drawn where a path's point lies on another path, on the inside of one of its segments (a tee).
Two paths that only cross, or meet end to end, get no dot; an end that carries an arrow keeps the arrow.

### Binding a signal (optional, indication only)

Sneak-right-click a plant device with the linker, then right-click a path (with no component over the cursor): the screen lists the
device's signals. Bound, the path is drawn in its colour while the signal is **above its threshold** and dim grey otherwise, as a
bound `mimic_line` does. Nothing moves: paths are static lines (the project owner's call). **Only plant signals can be bound** (one input per path, the same checks as for a
component: same dimension, within `linkRange`, loaded, permitted). A path has no output, so nothing here commands the plant.

### Saves, sync, rendering

The paths are saved in the panel block entity under `MimicPaths` (with `NextMimicId`), written only when the block has paths, so a
panel without any saves exactly as before and an older save loads unchanged. A damaged entry is dropped. They are sent with the full
panel state when something changes; a bound path's value travels as an ordinary value delta (addressed as `-localId`), batched like
every other, with no packet of its own. Rendering is baked: the lines, ends, junction dots and the arrows of an unbound path are flat
quads (mitred corners, triangular heads) recorded once into the block's GPU buffer with the components' static geometry, clipped to
the block so a path across blocks has no overdraw; only a bound path's lit overlay is drawn per frame, and it is pre-built.
Rounded and curved shapes are tessellated into short pieces when the mesh is built (at most 1024 points a path). It works on vertical, benchboard and console boards (a line is as thick and an arrow as true on a slope as on a wall) and with
and without shader packs.

## 2e. Premade boards: the board blueprint

A **board blueprint** (`bwr:board_blueprint`) puts a run of panel blocks in the world in one click, arranged the way they are
meant to stand together. The shipped boards are **blank shapes named by their form** (a vertical board, a benchboard, a duplex
board ...): panel blocks only, with no components, no mimic tape and no function, because a board is a board and you mount on it
whatever you want. Nothing is wired, as there is nothing on it. (The template format below can still carry a full board with
components, labels and tape for a data pack.)

### Using it

* One item for every board; the board it places is part of the stack. The creative tab holds one stack per board. In your
  hand, **right-click the air** to step to the next board (**sneak**: the one before it); the name and tooltip say which.
  (A selector screen would be one more screen to keep in step with the data packs; stepping is enough for a handful of
  boards. Crafting: paper, blue dye, an iron nugget and a vertical panel, shapeless.)
* While it is held and the crosshair is on a block, an **outline of the whole board** is drawn there, through walls: green
  when the board fits, and when something is in the way the blocked blocks are red and the rest yellow. The action bar says
  which. The outline is the shape of each panel block, so a duplex column shows its bench wedge and tilted header.
* **Right-click the block** to place it. The block in front of the clicked face (or the clicked block if it can be replaced)
  is the board's **front left corner as the operator sees it**; the panels face you, and the board stands to your right and
  away from you.
* It is **refused, and nothing changes**, when a block is in the way (the first is named), part of the board is outside the
  world or in an unloaded chunk, you may not build there (the same rule as placing a component: spawn protection, claims), the
  board would make a panel group wider or taller than `maxGroupColumns` / `maxGroupRows`, or a block would hold more components
  than `maxComponentsPerBlock` allows.
* **Creative: free.** **Survival: the board is paid for from your inventory** when it is placed: the panel blocks (one duplex
  item per column), one item for every component (any size of the item pays for it; a DX2000 recorder needs the DX2000 item) and
  the mimic tape its paths need (one per 32 cells, like drawing it). If anything is missing, nothing is placed and the missing
  items are listed (`Missing for Duplex board: 4 x Control Panel (Duplex Board)`). The blueprint is not used up.

### The eight shapes

The blueprint ships eight blank shapes, each **four blocks (4 m) wide**, named by their physical form, in this cycling order. They
come from the frames the first five boards (rod control, RPV level, RPS, ECCS, neutron monitoring) were built from, with the
function taken out: they carry **no components, no labels or captions, no mimic tape, no reserved spaces and no notes**, and no
name of a plant system. (The old per-function boards were removed; a blueprint saved with one of their ids places the first
shape, the vertical board.)

| Shape (file) | Frames | Panel blocks |
| --- | --- | --- |
| **Vertical board** (`vertical_board`) | vertical, 4 x 2 | 8 `control_panel_vertical` |
| **Back panel** (`back_panel`) | back panel, 4 x 2 | 8 `control_panel_back` |
| **Benchboard** (`benchboard`) | benchboard, 4 x 1 | 4 `control_panel_benchboard` |
| **Console** (`console`) | console, 4 x 1 | 4 `control_panel_console` |
| **Back panel with benchboard** (`back_panel_with_benchboard`) | back panel 4 x 2 above a benchboard 4 x 1 in front | 8 back + 4 benchboard |
| **Duplex board** (`duplex_board`) | duplex, 4 columns: the board two blocks high, the tilted header and the bench | 4 `control_panel_duplex` (one item per column) |
| **Control desk (1 m)** (`control_desk_1m`) | desk, 4 columns: four 1 m desks side by side, one run | 4 `control_panel_desk` |
| **Control desk (2 m)** (`control_desk_2m`) | desk_wide, 2 columns: two 2 m desks side by side, one run | 2 `control_panel_desk_wide` (each is two blocks) |

The control desks are placed as a run, like the others: a 1 m desk is one block and one item; a 2 m desk is two blocks placed by one
item (its right half, as the operator sees it, is the block whose item pays; the left half is placed to the operator's left and
costs nothing), both halves facing the way the board faces. A run of desks is one panel group, so a part can span the seams. A
desk's face is 16 cells per block by 10 deep (the top), so the cells beyond 10 take nothing in a template either. Four blocks is
the width of the other shapes; it is two 2 m desks or four 1 m ones. The header strip and canopy, the chamfer corners, the
plinths and the end caps are not blueprint shapes (no frame kind for them); place those by hand.

`tools-generate-boards.py` writes the eight files (`--check` fails when they differ).

### The template format (`data/<namespace>/panel_board/<name>.json`)

A data pack adds a board by shipping a file; `/reload` loads it and the blueprint finds it. The server sends the boards to the
clients when they join and on `/reload`. A file with any problem is logged (every problem with the entry it belongs to) and
left out; the other boards still load. `tools-generate-boards.py` writes the eight shipped shapes (`python tools-generate-boards.py`;
`--check` fails when the files differ from it); the JSON is the source, and the script is only the list of shapes.

```json
{
  "format": 1,
  "title": "My board", "description": "...", "source": "where the layout comes from (optional)", "order": 7,
  "todo": ["comments for whoever extends the board"],
  "frames": [ {"id": "main", "kind": "duplex", "columns": 5, "at": [0, 0, 0]} ],
  "components": [
    {"on": "main.bench", "type": "bwr:lamp", "at": [3, 4], "size": [2, 2], "label": "RHR-A-RUN", "caption": "RUN",
     "config": {"Color": "E02020", "Style": "ge", "Variant": "round"}},
    {"on": "main.bench", "type": "bwr:lamp", "at": [3, 8], "size": [2, 2], "label": "SCR-{name}",
     "repeat": {"count": 4, "step": [6, 0]}, "names": ["A", "B", "C", "D"]}
  ],
  "reserved": [ {"on": "main.board", "at": [0, 0], "size": [24, 12], "for": "bwr:controller_station", "note": "TODO ..."} ],
  "mimic": [ {"on": "main.board", "points": [[2, 2], [30, 2]], "style": {"Color": "2E7DE0", "FlowEvery": 16, "EndEnd": 1}} ]
}
```

* **frames** are runs of panel blocks. `kind` is `duplex` (one item per column: surfaces `board` 2 blocks tall, `header`,
  `bench`), `vertical`, `benchboard`, `console`, `back_panel`, `desk` (1 m control desks, one block each, one row) or `desk_wide` (2 m
  control desks: `columns` counts desks, two blocks each, one row; the item places both halves) (surface `face`; a desk's face is 10 cells deep). `at` is `[right, up, forward]` in blocks from the
  board's origin (right of the operator, up, toward the operator); for a duplex it is the bench of the left column, for the
  rest the top left block (rows go down, on a benchboard also toward the operator). A surface is named `<frame>.<part>`, for
  example `main.bench`; its cells are 16 per block, x to the operator's right and y down. Frames may not share a block, a group
  may be at most 16 x 8 blocks.
* **components** say which surface, which `type`, where (`at`, cells), how big (`size`, **required**: a board never takes a
  type's default size, so it cannot change when a default does; a size has to be one of the type's sizes, or one of the doubled
  real sizes the parser knows, such as a dial 4 x 4 or a lamp 2 x 2), and then `label` (the component's wiring tag, at most 16
  characters, unique in the board), `caption` (the printed text under it) and `config`: any field of the part's wrench screen
  by its key (`Min`, `Band1Low`, `Text`, `Names`, `Style`, `Variant`, ...), checked against the real field: a number in range,
  a text not too long, a choice from its list, a colour as a number or an `"RRGGBB"` string. `repeat` (`count`, or `cols` and
  `rows`, and a `step` in cells) makes copies; in `label`, `caption` and the text values of `config`, `{n}` is the copy number
  from 1, `{i}` from 0, `{col}` and `{row}` its place in the grid and `{name}` the copy's entry of `names`.
* **reserved** keeps a space empty for a part that does not exist yet (`for` is its future type id, `note` says what goes
  there). It is checked like a component (inside the surface, over nothing) and left empty when the board is placed. This is
  the "commented TODO" of the format. No shipped shape uses it.
* **mimic** are tape paths (2 to 64 points, in cells of the surface; `style` is any field of the mimic path screen).
* Wiring is not part of a template.

The checks (`BoardTemplateParser`): every type and size exists, every component lies inside its surface and spans no more
blocks than its type allows, nothing overlaps (components and reserved spaces together), labels are unique, no panel block holds
more components than `maxComponentsPerBlock` (256 by default), every frame fits the group limits.

## 3. Worked example: a small reactor control room

A vertical board five blocks wide and three high (one group, 80 x 48 cells; see the component sizes above). Link the reactor controller once,
then wire left to right. Signal and command keys are in `SIGNALS.md`. Component appearance and settings
(ranges, bands, formats, alarm setpoints) are each component's own wrench screen; this example is about the
wiring, which is identical for every type.

0. **Valve nameplates.** A nameplate holds up to three lines of text, a small field at each bottom corner (`16`,
   `1101 PSIG`), an optional coloured tag with its own text (a red `PAM`), an optional coloured dot (both at the bottom
   left) and an optional coloured stripe down the left edge (red on the ADS valves), all in the wrench screen: the
   Columbia SRV plates. An old one-line plate loads into line 1.
1. **Nameplates.** A row of nameplates along the top: `REACTOR`, `POWER`, `MSIV`. Static engraved text
   (wrench screen), or changed from CC with `setText`.
2. **Reactor pressure dial** (round dial). Sneak-right-click the reactor controller with the linker.
   Right-click the dial: port *value*, mode *Plant*, signal `pressure` (Dome pressure, psig), Apply. Set the
   dial's range to 0 to 1400 in the wrench screen.
3. **Power display** (7-segment). Same device, signal `aprm_percent`. With no signal (reactor not formed,
   chunk unloaded) a display shows dashes.
4. **MSIV control switch with lamps.** Sneak-right-click the MSIV with the linker.
   * Control switch (OPEN on the left / NORMAL / CLOSE on the right, spring return; every control switch turns
     clockwise, to the right, to CLOSE, the on action (CLOSE a breaker, START, CLOSE a valve) and counterclockwise, to the
     left, to OPEN, the off action (OPEN a breaker, STOP, OPEN a valve); the *Right (on) legend* and *Left (off) legend*
     fields name the two sides): right-click it, an *output* port, mode *Plant*,
     command `open` (Open / close), **twice**, both *momentary*: output `open` (the left turn) with value 1, and output
     `close` (the right turn) with value 0 (the screen suggests exactly this). The device treats 0.5 and above as open.
     Turning the switch left to OPEN sends 1 once; the spring return to NORMAL sends nothing, so the valve stays
     open until the switch is turned right to CLOSE. Operating it commands the valve exactly as CC's
     `open()`/`close()` would. On an unpowered valve the open demand is recorded and the valve opens when
     power returns.
   * Open-position display (7-segment, format `{0:3.0f}`): input *value*, mode *Plant*, signal `position`,
     **Scale 100** (press *Fraction to %*). It reads `100` with the valve fully open, `0` closed, and the
     travel in between.
   * Red lamp (red is always the on lamp: on / closed, running, breaker closed): input *state*, mode *Plant*, signal `position`. It lights for any non-zero position, so
     it glows while the valve is open or opening.
   * Green lamp (closed; green is always the off lamp): input *state*, mode *Plant*, signal `position` on a second lamp plus a nameplate
     `CLOSED`; or, to show the demand rather than the valve, mode *Component* reading the switch's output.
   * Label the lamps with nameplates: colour is never the only cue.
5. **High-pressure annunciator** (annunciator window, or one tile of an annunciator box). An old window has one input, port *Input*; a box has one port per tile, named `r<row>c<column>` from 1 ("Tile row 1, column 1"), and each tile is picked and set in the editor (or the binding screen): mode *Plant*, signal
   `pressure`. In its wrench screen set *Alarm when input is* **Above** and *Alarm setpoint* 1050 (the setpoint is in the units of
   the wired signal, here psig; the default of 0.5 suits an on/off signal only). Put an Annunciator Control Module on the same
   joined board, with the same *Annunciator group* number as the window (both default to 1), or a pushbutton whose *Button role* is
   ACK. A new alarm flashes fast and the board's horn sounds; ACK makes the window steady and stops the horn; when the pressure
   falls back the window flashes slowly with a bell (ring-back) until you press ACK a second time, and then it goes out. With *Reset*
   set to Manual it stays steady after the first ACK and RESET clears it. *Mode* Silent keeps the flashing but never sounds the horn
   or the bell; *Mode* Indicator makes the tile a plain light (lit while the pressure is above 1050, nothing to acknowledge). The window has no acknowledge input of its own. The
   annunciator only displays; it never commands.
6. **Scram pushbutton** under a `SCRAM` nameplate: *output*, mode *Plant*, command `scram` on the reactor
   controller. `scram` is a PULSE command, so it fires on press only.
7. **Horn via redstone.** A toggle switch `HORN`: *output*, mode *Redstone*, scale 15. Switch it on and the
   block behind the board is powered; put a note block or a lamp there.

What the example shows: values flow plant to display with no player action; commands flow from controls to
the plant only when someone operates a control; lamps and nameplates carry text.

### 6.6 Plant computer (`bwr:plant_computer`)

A safety parameter display: a lit screen of text, numbers, bars, trends and green / amber / red tiles, up to 4 x 4 blocks. A CC
program draws it (`bwr_plant_computer`: pages, text lines, numeric fields with units and alarm colours, bars, trend plots, a
safety function tile grid, soft keys that raise `plant_computer_touch`), or it shows a built-in page (reactor overview, trends,
flows) read from the reactor its one input, `reactor`, is bound to with the Networking Wrench. Read only towards the plant: no
outputs, no sinks. Full API, limits and how it works: [PLANT-COMPUTER.md](PLANT-COMPUTER.md); a complete SPDS program:
`docs/lua/spds.lua`.

## 4. CC:Tweaked reference

Soft dependency: panels, the linker and everything above work without CC. With CC, **any block of a panel
group** is the peripheral `bwr_panel` for the whole group. Components are addressed by **label** (unique in
the group, shown in the wrench screen; auto-assigned like `LP-1`).

**Label uniqueness.** Labels are unique when you place a component and when you rename one with the wrench (a
rename to a label already used in the group is refused and the old label stays). Joining two groups can bring
two equal labels together (both walls had `PB-1`). When a group forms or merges, the duplicates among its
loaded blocks are renamed once: in order of owner block position (Minecraft `BlockPos` order: lowest Y, then
Z, then X), then component id, the first holder keeps the label and each later one becomes the next free
`PREFIX-n` (for auto labels like `PB-1`) or `label-2`, `label-3`... (for custom labels). A rename is saved and
synced like a wrench edit. Renames only move away from a clash and never back, so splitting and re-joining
walls does not rename again; a block in an unloaded chunk is not touched until it loads and its group is
recomputed. Scripts should read labels with `list()` instead of hard-coding them after joining walls. If two
components ever do share a label, `list()` and `getInputs()` still show both (the first by position as
`label`, the others as `label#2`, `label#3`) and `get(label)` is deterministic.

```lua
local panel = peripheral.find("bwr_panel")
```

Arguments are numbers, strings and booleans (and a table of strings for `blit`, `setTileText`, and a table of values for `plantSet`). Every call runs on the
server thread; a bad label or argument raises an error.

| Call | Returns | Description |
| --- | --- | --- |
| `list()` | `{label = {type, width, height}}` | Everything on the group |
| `get(label)` | `{type, label, width, height, inputs = {port = value}, outputs = {port = value}}` | Live values; an input with no signal is absent |
| `getInputs()` | `{label = {port = value}}` | The current **output** of every control (switches, knobs, buttons): the "inputs" a program reads |
| `set(label, value)` | boolean | Sets the first input of a component that is wired to **CC**. Errors if that input has another source or the value is not finite |
| `setPort(label, port, value)` | boolean | Same, for the input named `port` (keys as in `get(label).inputs`) |
| `getTile(label, row, column)` | table | One tile of an annunciator box (row and column from 1; an old window answers as row 1, column 1): its legend lines, state, condition, setpoint, group, reset mode, `mode` (`alarm`, `silent`, `indicator`) and input |
| `getTileByIndex(label, index)` | table | Same, by tile index from 1 (row by row) |
| `getTiles(label)` | `{columns, rows, tiles = {index = tile}}` | Every tile that is wired, has text or is not normal |
| `setTile(label, row, column, value)` | boolean | Sets the CC-wired input of one tile (like `setPort`; the tile must be wired to CC) |
| `setTileText(label, row, column, lines)` | boolean (changed) | Sets up to four legend lines of one tile (each cut to 12 characters). Sent once per tick however many tiles change |
| `setTileMode(label, row, column, mode)` | boolean (changed) | Sets the alarm behaviour of one tile: `"alarm"`, `"silent"` or `"indicator"` (anything else is an error) |
| `setText(label, text)` | boolean (changed) | Text of a nameplate (line 1), a text display, or the caption of a core display or rod select matrix |
| `setTextField(label, field, text)` | boolean (changed) | One named text field: a nameplate's `line1`..`line3`, `cornerLeft`, `cornerRight`, `tag`; a core display's or matrix's `caption`. An unknown field is an error that lists the component's fields |
| `getSize(label)` | `width, height` | Pixels (graphic display) or characters and rows (character LCD) |
| `clear(label, color)` | boolean | Clears to a palette colour; an LCD clears its text and ignores the colour |
| `setPixel(label, x, y, color)` | boolean | Graphic display |
| `fill(label, x, y, w, h, color)` | boolean | Graphic display |
| `drawText(label, x, y, text, color)` | boolean | Graphic display |
| `blit(label, rows)` | boolean | `rows` is a table of hex strings, one palette index per digit, from the top-left |
| `setPalette(label, index, rgb)` | boolean | `rgb` as `0xRRGGBB` |
| `write(label, row, column, text)` | boolean | Character LCD, 0-based |
| `getTile(label, row, column)` | table | One tile of an annunciator box (row and column from 1; an old window is row 1 column 1): `row`, `column`, `index`, `port`, `lines`, `blank`, `color`, `condition`, `setpoint`, `deadband`, `group`, `reset`, `mode` (`alarm`, `silent`, `indicator`), `state` (`normal`, `alarm`, `acked`, `ringback`; an indicator is always `normal`), `wired`, `input`. Read only |
| `getTileByIndex(label, index)` | table | The same tile by its number from 1, counted row by row |
| `getTiles(label)` | `{columns, rows, tiles = {[index] = tile}}` | Every tile that is set up (text or a signal) or not at rest; a blank tile is left out |
| `setTile(label, row, column, value)` | boolean | Value of the CC-wired input of one tile (port `r<row>c<col>`); the tile must be wired to CC in the binding screen |
| `setTileText(label, row, column, lines)` | boolean (changed) | Legend of one tile: a table of up to four strings, each cut to 12 characters. Only the text; colour, condition and group are set in the editor |
| `setTileMode(label, row, column, mode)` | boolean (changed) | Alarm behaviour of one tile: `"alarm"` (full sequence with horn and bell), `"silent"` (same flashing, ACK and RESET, never the horn or bell) or `"indicator"` (plain ON/OFF light, nothing to acknowledge). Anything else is an error. An old window is row 1, column 1 |

The drawing calls work on components whose data implements `PanelDrawTarget`; on anything else they raise
"is not a drawable display". Drawing is coalesced: however many calls arrive in a tick, each watching client
gets one update.

**Event** `bwr_panel_input`: `event, name, label, value, port = os.pullEvent("bwr_panel_input")` whenever a
player operates a control, for every computer attached to the group (also fires for outputs wired to
nothing, and is not raised by `set`). `name` is the peripheral name the computer sees for the panel, like the
first argument of `monitor_touch`: `"top"` for a panel the computer touches, or `"bwr_panel_3"` through a
wired modem. Labels are unique only within a group, so with two walls on one computer use `name` to tell
them apart. A computer gets **one** event per change per group, even when it is attached to several blocks
of the group (say a side plus a modem on another block); the `name` is then the one that was attached first
(if that detaches, the next one). A computer attached to two different groups sees each group's events under
that group's name.

```lua
local panel = peripheral.find("bwr_panel")
local reactor = peripheral.find("bwr_reactor")
panel.setText("NP-2", "TURBINE ONLINE")

local function refresh()          -- the display follows the plant, not the switches
  while true do
    panel.set("DISP-POWER", reactor.getAprmPercent())
    sleep(1)
  end
end

local function controls()         -- the controls act only when someone operates them
  while true do
    local _, name, label, value, port = os.pullEvent("bwr_panel_input")
    if name == peripheral.getName(panel) and label == "SW-MSIV" then
      peripheral.find("bwr_msiv").setOpen(value >= 0.5)
    end
  end
end

parallel.waitForAny(refresh, controls)
```

Several panels on one computer (two walls through modems):

```lua
local panels = {}
for _, n in ipairs(peripheral.getNames()) do
  if peripheral.getType(n) == "bwr_panel" then panels[n] = peripheral.wrap(n) end
end
while true do
  local _, name, label, value, port = os.pullEvent("bwr_panel_input")
  local panel = panels[name]
  if panel then
    print(name, label, port, value)
    panel.setText("NP-1", label .. "=" .. value)
  end
end
```

(Wire `DISP-POWER`'s input to **CC** in the binding screen first. The reactor and MSIV peripheral calls are
the existing `bwr_reactor` / `bwr_msiv` API.)

### Machine peripherals: names and CC ports

Every plant machine peripheral (not the panel) has four more calls, besides its own. They are the program's own
doing: nothing names or numbers machines in bulk.

| Call | Returns | Description |
| --- | --- | --- |
| `getName()` | string | The machine's name (its equipment tag), `""` when it has none |
| `setName(text)` | string | Sets the name (cleaned, at most 24 characters) and returns it; `""` clears it |
| `getPort()` | number or nil | The CC port, 0 to 9999, or nil when none is set |
| `setPort(n)` | number | Sets the CC port; an error unless `n` is a whole number from 0 to 9999 |

A panel input can read a machine by port (the binding screen's *CC network* mode). Two machines on one port on the
same wired network make that port read no signal; the wrench Networking screen shows the conflict.

## 5. Saves, limits, behaviour worth knowing

* Bindings save **absolute positions** (plant devices, component owners) and the CC value; a world copied
  elsewhere keeps pointing at the old positions.
* A binding to an unknown (future or malformed) kind is preserved untouched and reads no signal.
* Redstone input and output share the back face. A panel reading the same conductor block it powers ignores
  its own output, so it cannot latch itself.
* Mimic paths: at most 64 points per path and 128 paths per panel block (fixed, not configurable); see section 2d.
* `bwr-panels.toml`: `sampleTicks` (2), `linkRange` (64), `maxGroupColumns` (16), `maxGroupRows` (8),
  `maxComponentsPerBlock` (256; 64 before real sizes), `maxLabelLength` (16).
* Network protocol version 22 (22 added the size picker's `panel_set_size`, client to server: the hand, and an index into the held component item's sizes, refused for any other item or index; 21 the Networking Wrench; 20 the mimic tape's `mimic_use`, `mimic_mode`, `mimic_configure` and `mimic_open_config`; 19 added the recorder's free message packet `panel_recorder_message`). Packets: `panel_linker_open` and `panel_bind` (client to server, validated:
  reach, claim permission, the linker's own device, dimension, range, key exists, momentary value within the
  command's range), `panel_linker_screen`
  (server to client), and `panel_content` (server to client: bounded display content patches, at most one per
  component per tick).


## 6. Control hardware from the research gaps (CR-PANELS-BWR / PWR research, "Gaps")

Five parts the two research reports found missing. All are drawn in code (no Blender model), start at **twice their real
size** (the exact real size is the next size up in the list: right-click air with the item or hold the size-picker key and click for the picker) and
**decide nothing**: outputs change only when a player operates a control, and displays only show what they are bound to.

### 6.1 Controller station (`bwr:controller_station`)

A manual/auto station (General Power / Bailey / Foxboro hand-auto): one scale with the **process variable pointer** (red, right of the
line) and the **setpoint pointer** (green, left) over the span Min to Max, the **demand bar** beside it (amber in MAN, green in
AUTO), **AUTO** and **MAN** lamp pushbuttons, **RAISE** and **LOWER** pushbuttons (hold to keep stepping, about five steps a
second; the mouse wheel steps too).

| | |
| --- | --- |
| Inputs | `pv` (process variable, in the scale units), `setpoint` (optional: bound = remote setpoint, unbound = the station's own), `auto_demand` (0 to 100 %, an outside demand: when it has a signal AUTO follows it instead of the PID) |
| Outputs | `demand` (0 to 100: what the machine is told, in MAN and in AUTO), `mode` (0 MAN, 1 AUTO), `raise` and `lower` (1 only while held), `setpoint` (the local setpoint, in the scale units) |
| Config | Min, Max, Units, Step (% of demand per press), Setpoint step (% of span per press), and the AUTO PID: Kp, Ti, Td, reverse action, output low and high limits |

* **MAN:** RAISE / LOWER / wheel move `demand` by Step. A program may also SET it. **Nothing runs in MAN**: the demand is whatever
  the hand left, and a new station is in MAN at 0.
* **AUTO (the PID):** the station runs a PID, and only for as long as the player has selected AUTO, so that the process variable
  follows the setpoint by moving `demand`. RAISE / LOWER / wheel move the local setpoint (Setpoint step); with a bound
  setpoint they move nothing (the `raise` / `lower` pulses still show). A program may not set the demand in AUTO.
* **The law** is the velocity form, on percentages of the scale's span, once for every sample of the panel (every
  `sampleTicks`, 2 ticks = 0.1 s by default): `du = Kp * ( -dPV + dt / Ti * e - Td / dt * d2PVf )`, `e = SP - PV` (reverse
  action flips the signs: the output rises as the PV rises). The proportional and derivative terms act on the measurement, so a
  setpoint change goes through the integral only and never kicks the output; the derivative is filtered (time constant Td / 8).
* **Defaults** (conservative: slow, and stable on a plant with a unit gain and lags of a few seconds): Kp 0.5, Ti 20 s, Td 0
  (off), direct action, output limits 0 and 100. Tune for the plant: Kp 1 with Ti 5 s settles a recirculation pump to within 2 %
  in 20 to 30 s without overshoot (the defaults take about 160 s); a plant with almost no lag (a valve position as the PV) rings
  at Kp near 1, so keep Kp below 0.8 there. Kp 0.01 to 100, Ti 0.5 to 3600 s, Td 0 to 600 s, limits 0 to 100 with at least 1 between
  them (otherwise both reset to 0 and 100).
* **Bumpless both ways:** the state is the demand itself. Selecting AUTO starts from the demand MAN left (the first samples
  only learn the PV), and selecting MAN keeps the last output. Nothing is saved for the PID except the settings, and those
  only when not default; a reload starts it afresh the same way.
* **Limits and anti-windup:** the new demand is clamped to the output limits, and there is no separate integral to run away, so
  the output leaves a limit as soon as the error changes sign.
* **No PV signal (NaN) in AUTO:** the PID freezes the demand and forgets its memory, so nothing winds up and nothing kicks when
  the signal returns (a gap of more than 5 s between samples, an unloaded panel, is treated the same way).
* **An outside demand overrides the PID:** with a signal on `auto_demand`, AUTO follows it (clamped to 0 to 100) and the
  `demand` output follows it too, at once when AUTO is selected and on every sample after; the PID idles. Take the signal away
  and the PID starts from where the demand is. So the bar is always the output, and MAN after AUTO never bumps.
* **Wiring `demand` to a machine:** `demand` is 0 to 100, a command is usually 0 to 1 (a valve, a pump speed) or 0 to 1.2
  (recirculation flow), so the Scale of the sink has to be the command's top divided by 100. The panel link screen now starts
  a station's `demand` binding at that scale (0.01, 0.012, 15 for a 1500 MW grid tie, ...; any other output starts at 1 as
  before, and you can still type another). Before, it started at 1 and the machine refused everything above 1 percent, so the
  station seemed not to drive it. A grid tie's MW commands are listed up to the server's `gridTieMaxMW` (1,500 by default), not
  the 48,000 MW engineering bound it declares, because it refuses anything over the cap.
* Saved: mode (only AUTO), demand (only when not 0), local setpoint (as a fraction of the span, only when not mid-span).
  A data pack board places it by the id `bwr:controller_station`.

### 6.2 Synchroscope (`bwr:synchroscope`)

A round meter: 12 o'clock is in phase, clockwise is FAST (the generator leads). Inputs `phase` (degrees, -180 to 180: the grid
tie `phase_degrees`) and `slip` (Hz, positive when fast: its `slip_hz`). With only `slip` the pointer turns by itself at the slip
rate (a turn a second per hertz); with `phase` it follows it the short way round; with both it dead reckons between samples. The
two lamps under the dial are the synchronising lamps across the open breaker, wired the dark lamp way: each sees the difference of
the generator and the grid voltage, 2 V |sin(delta / 2)| for equal voltages, so **both lamps are dark in phase and brightest at 180
degrees out of phase** (their power goes as sin squared of half the angle: half bright at 90 degrees), with a continuous brightness
in between that pulses at the slip frequency as the pointer turns. The mod models no voltage magnitude, so there is no magnitude
difference added. No outputs. Config: reverse sense, the two lamp colours.

The two lamps are **indicators, not buttons** (they are round lenses; the dial is the only thing that moves, and nothing on the
instrument can be pressed). Closing the breaker is a separate pushbutton wired to the grid tie's `close_breaker` (and `trip_breaker`
to open it). Once the breaker is closed the tie publishes no phase and no slip (see GRID-TIE-SPEC.md 4.1), so the instrument has no
signal: the pointer rests at 12 o'clock (SYNC) behind its red flag and both lamps go out, as a synchroscope is switched off after
synchronising. The green triangle at 12 o'clock is the in-phase mark, not a window: the grid tie's own window (|angle| <= 10
degrees and |slip| <= 0.067 Hz) is the `within_sync_window` signal.

### 6.3 Two-pen strip recorder (`bwr:two_pen_recorder`)

The strip chart with exactly two pens, red and green, inputs `pen1` and `pen2`, each pen on its own scale (Min / Max and Min2 /
Max2), paper span 10 s to an hour. The chart scrolls **upward** from the pens at the bottom edge; each pen holds its last value
between changes. History is recorded on change (a pen that does not move costs nothing) and saved like the strip chart history.

### 6.4 Joystick bypass switch (`bwr:joystick_switch`)

A Square-D style joystick with five positions. Click the plate on the side you want; click the middle to centre. Outputs `up`,
`down`, `left`, `right` (never two at once) and `position` (0 centre, 1 up, 2 down, 3 left, 4 right). Config: **Spring return**
(the lever returns to the centre when the use key is let go, with the usual fail-safe; the four way spring joystick) and the four
legends. Without the spring it stays where it was put, also across a restart.

### 6.5 LED rod pattern display (`bwr:led_rod_display`)

Two small LEDs, amber over red, for every rod in core layout. Like the full core display it has one input, `core`, bound with the
linker to the reactor controller (`formed` is the natural signal), reads the same snapshot and is dark when nothing formed is
bound. Pattern (config): **position**, amber a rod that is withdrawn but not fully out, red a rod fully out; **fault**, amber a
rod with accumulator trouble, red a rod drifting. The selected rod of the reactor is framed in white. Tile 1 to 3 cells a rod. No
outputs. It keeps the 4 block limit of ordinary components (the 8 blocks of the full core display are its own).

### 6.7 Interlock relay (`bwr:interlock_relay`)

"If A happens, B happens", built by the player with no Lua. It is the one hardware part from which the mod lets the *player's
own logic* act on a panel's own: a relay's trip fires its sinks (everywhere else a sink fires only when a player operates a
control). The mod still decides nothing: **a new relay has no setpoint, no channel, no delay and no action.** Every condition,
number and wire is yours; what you leave unwired it cannot do, and `checkNoProtectionLogic` keeps passing because there is no
plant knowledge in it. Use it for a reactor protection system (RPS), "turbine overspeed closes the MSIVs", "generator frequency
low trips the generator breaker", or any other interlock.

**The face** (default 16 x 12 cells; 8 x 6, 12 x 9 and 24 x 18 too): a legend you type, a status window that reads **NORMAL**
(green), **TRIPPED** (red) or **BYPASSED** (amber), four first-out lamps with the channel names under them, and two buttons,
**RESET** (lower left) and **TEST** (lower right). Click a button with the bare hand. The window shows the relay's state; a relay
that is bypassed *and* already tripped says TRIPPED (a trip that is in stays until reset).

| | |
| --- | --- |
| Inputs | `trip1` to `trip4` (the channels), `reset`, `bypass`. Each is any input source: a plant signal (with the usual scale and offset), another component's output in the same group (a key switch for the bypass, a pushbutton for the reset, **another relay's state**), redstone, CC, a constant |
| Outputs | `state` (1 while tripped), `tripped1` to `tripped4` (1 while that channel is in the trip, the first-out lamps; they stay until reset) |
| Config | Legend; **Channels in use** (N) 1 to 4; **Trips when** (K, how many channels agree) 1 to 4 (never more than N); **After a trip** (**Stays tripped until RESET**, or resets itself when clear); the **Reset input**, **Bypass input** and **On trip** lines; for each channel: lamp name (6 characters), comparison (above, below, true, false), setpoint, reset deadband, delay in seconds |

* **Channels.** Channel *n* is a comparison of its input with its setpoint: **above** (input > setpoint), **below**
  (input < setpoint), **true** (the input is 0.5 or above) or **false** (below 0.5). Above clears only once the input is below
  *setpoint minus deadband* (below: above *setpoint plus deadband*), so a noisy signal does not chatter. **No signal never trips a
  channel.** A channel counts once its condition has held **without a break for its delay** (0 = instant, up to 3600 s); a break
  restarts the delay. Delays run on the panel's own timer list and nothing else (the relay has no ticker).
* **Voting.** The relay trips when **K of the N channels in use** have counted. K = 1 is OR, K = N is AND, 2 of 3 and 2 of 4 are
  voting logic. Relays feed relays (an output is just another input source), so the layers of a real RPS can be built.
* **Seal-in.** A tripped relay stays tripped until reset: the condition clearing does nothing. The first-out lamps remember which
  channels were in the trip (and any that join it while it is tripped).
* **Reset** is the **rising edge of the `reset` input** (wire a pushbutton) or the face RESET button. It works **only once fewer
  than K conditions hold**, that is once the demand to trip has cleared; before that it is refused (the action bar says so) and the
  relay stays tripped. **Under bypass a reset is allowed even while the trip condition still holds**, as in a real plant where the
  trip signal is bypassed for maintenance; the relay then reads BYPASSED. **Auto reset**, off unless you switch it on, resets by itself once the demand
  has cleared (a trip made with TEST is never auto-reset).
* **Bypass.** While the `bypass` input is 1 or more the relay never trips, TEST included, and no delay runs. A trip that is already
  in stays until reset. Lifting the bypass with the condition still there trips it (after its delay), live.
* **TEST** trips the relay, fires its sinks and lights no first-out lamp, so you can check the wiring end to end. **It really sends
  its commands**: a relay wired to `scram_channel_a` scrams, one wired to an MSIV closes it. Test at shutdown, or bypass the relay first
  (TEST is refused under bypass).
* **Settings screen.** The relay has its own settings screen (Panel Wrench): **Channels in use** with each input beside its setpoint,
  units and live value. A channel wired above *Channels in use* is ignored, so the count rises when you wire one and the screen warns you.
* **What it fires.** The relay's outputs go through the same sinks as any control, each once per **change** of that output:
  a plant command (**momentary** sinks fit best: the fixed value on a rise, nothing on the reset), a redstone signal, the CC event
  `bwr_panel_input`. A momentary sink on `state`: MSIV `open` = 0 closes a valve, the reactor's `scram_channel_a` = 1 trips channel A, the
  grid tie's `trip_breaker` = 1 opens the breaker. A *follow* sink would also send its value x scale on the return to 0 (the reset).
* **It never fires on load.** A trip made before a save is still tripped after a restart and does not fire again; **loading the world,
  re-reading inputs, binding a source or editing a setting never trips or resets the relay.** A channel whose condition is already
  true at such a moment is *blocked* until it has cleared once, so wiring a relay to a plant that is in alarm does not fire it either;
  the next real crossing does. The same goes for a machine's signal that comes back with its condition true (its chunk just loaded,
  the device was rebuilt): a signal appearing is not a crossing. Delays that were running are not saved (they start again when the relay next sees the condition).
* **Cost.** It runs from the panel's own sampling and from component inputs that are pushed to it: no block ticker. A relay with no plant
  or redstone input is never sampled and costs nothing.
* **CC.** `get(label)` and `getInputs()` already show its outputs. `relayInfo(label)` returns `{tripped, byTest, bypassed, demand, channels,
  required, autoReset, legend, firstOut = {[1..4]}, condition = {[1..4]}, channel = {[n] = {mode, setpoint, deadband, delay, name}}}`;
  `relayReset(label)` presses RESET (true if it reset). `setPort(label, "reset", 1)` on a CC-wired `reset` input is the same on a
  rising edge; `setPort(label, "bypass", 1)` bypasses it. Settings are the wrench screen's (or `setPort` for a CC-wired channel).

#### Building an RPS with relays (one out of two taken twice)

The reactor offers the two manual scram channels as commands, `scram_channel_a` and `scram_channel_b` (one pulse trips that
channel; it seals in until the scram reset), and as signals of the same name (1 while tripped). One channel alone is a half scram; both
tripped scram the reactor, and the reactor's reset (`reset_scram`) clears both. Wire them so:

1. **One relay per sensor.** Place relays *A1*, *A2* (and *B1*, *B2*). Each takes one channel: bind `trip1` to the sensor (for example the reactor's `pressure`, or its `power` with scale 100 for percent power) and type your own setpoint and delay.
2. **One relay per trip system.** Place *TRIP-A*: Channels 2, K = 1, channel 1 and 2 comparison **true**; bind `trip1` to *A1*'s `state`
   and `trip2` to *A2*'s `state` (the binding screen's Component mode). K = 1 is an OR: any of channel A's sensors trips trip system A. (Use K = 2 and three sensor relays for 2 out of 3 voting.)
3. **Drive the reactor.** Link the reactor with the Panel Linker, bind *TRIP-A*'s `state` output to the reactor's **`scram_channel_a`**
   with mode **momentary** and value 1. Do the same for *TRIP-B* and `scram_channel_b`.
4. **Reset.** Put a pushbutton on each relay's `reset` input (or use the face RESET), reset the sensor relays and trip relays once their
   sensors clear, and then reset the reactor's scram.
5. **Test.** Press TEST on *TRIP-A*: channel A trips and the reactor does not scram. Reset it, press TEST on both: the reactor scrams.
   Never rely on a trip system you have not tested.

Put a key switch on each sensor relay's `bypass` for a surveillance test. Add a lamp on each relay's `state` (and the first-out lamps on the
face) so the operators see which channel tripped.

#### Building "turbine overspeed closes the MSIVs"

1. Place a relay. Set Channels 1, comparison **above**, and the setpoint you want in percent of rated speed, for example 110 (the number is yours).
2. Link the nuclear generator, bind `trip1` to its **`speed_percent`** (or `rpm` for rpm). Add a delay of a second or two if you want one.
3. Link each MSIV, bind the relay's `state` to its **`open`** command, mode **momentary**, value **0**.
4. TEST it. The valves close, the relay stays TRIPPED, and RESET (once the speed is back below the setpoint) arms it again. The valves stay shut
   until you open them: reset does not send anything.
