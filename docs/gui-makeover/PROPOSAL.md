# GUI makeover: survey and proposal

Status: **phase 1 is built** (palette A; items 1, 3 to 7, 9 to 11, 15, 16, 18, 19 tags, 22, 25, 27, 34 and the S items of
section D). What it looks like now: `after/` (every screen) and `after/sheets/` (before and after, side by side); what
changed: `CHANGELOG.md`, "GUI makeover (phase 1)". The rest of this document is the proposal as it was written, before
any mod code changed. **Phase 2 is built too** (items 12, 13, 14, 17, 20, 21, 24 and the flagship screens 28, 30, 32;
branch `gui-phase2` off `07369c76`): the changed states are in `after/` (the fifth annunciator is PERIOD; manual scram is two buttons, A and B; the turbine screens use the seven-segment displays), and `after/sheets/` has phase 1 beside phase 2
(`28-`, `30-`, `32-`, `17-...other-screens`) and each new instrument on its own (`12-` to `24-`); what changed:
`CHANGELOG.md`, "GUI makeover (phase 2)". Left out of phase 2: the flashing acknowledge of item 14, and a screen that
uses the vertical meter of item 12. **Phase 3** (branch `a63-gui` off `3b959014`): the flashing acknowledge of item 14 (reactor
panel and turbine auxiliaries; the state is kept on the machine), items 31 (Terry turbine) and 37 (turbine valve), and item 33
for the reprocessing plant and the isotope separator (not the RTGs); sheets `14-alarm-windows-acknowledge`, `31-`, `33-`, `37-`
and `00-phase3-smallest-window`; what changed: `CHANGELOG.md`, "GUI makeover (phase 3)". Not started: items 2, 8, 19 (ghost
icons), 23, 26, 29, 33 for the RTG and the Large RTG, 35, 36, 38 to 42, a screen for the vertical meter, and the M items of section D.
Phase 1 was branch `gui-makeover` (off `e027acb4`). Pictures: `mockups/` (proposed) and `current/` (the screens before phase 1).

## 1. What exists today

* 31 machine screens in `mod/src/main/java/dev/bwr/mod/gui/client`, all built on `BwrScreen` and the style package
  `gui/client/style` (`BwrStyle` tokens, `Ui` drawing primitives, `Layout` element tree, `BwrButton`, `BwrTab`,
  `BwrEditBox`), from the alpha.44 overhaul described in `GUI-AUDIT.md`.
* A screen does not draw pixels. It builds a tree of `Layout` elements (card, row, meter, chip, tabs, controls...) and
  the elements draw with `Ui`. Only five files outside the style package call `g.fill` or hold a colour literal
  (`BwrScreen`, `FabricationDeskScreen`, `FractionSlider`, `OilFilterScreen`, the lattice map and its colour tables).
  **This is what makes a reskin cheap: most of the look lives in about ten methods.**
* There are no GUI textures apart from the guide book cover (`textures/gui/guide_book.png`). Everything is rectangle
  fills, batched into one draw call per frame (`Ui.batch`).
* The look is a flat, dark blue-slate "dashboard": blue title bar, 1 px borders, light blue section headings, values
  as plain text, one kind of bar. It is clean and readable, and it passes every layout check, but nothing on it looks
  like an instrument. Every machine reads as the same table of numbers.
* The in-world control panels already have a real instrument language (`panel/client/EdgewiseGaugeModel`,
  `DialGaugeModel`, `AnnunciatorModel`, `LcdModel`): black bezel `#23282C`, cream scale `#E9E5D4`, black ink
  `#202020`, red pointer `#D03010`, blue demand bug `#1B6FE0`, on green-grey painted consoles (`apron.png`
  `#3E4943`, `kick.png` `#2F3A34`). The machine screens share none of it.

Current screenshots: `current/NN-name.png`, 149 states, the machine panel cropped out of the GUI-scale-3 shots of
`GuiScreenCheck` (run once on this branch: PASS, 0 violations). The full 1920 x 1080 shots for scales 2, 3, 4 and
the 320 x 240 floor are in `mod/run/turbineModelCheck/gui-check/` of this worktree (164 MB, not committed).

## 2. References: why other mods' machine screens read as "real"

Style inspiration only. Nothing below was copied, traced or measured from; every pixel in the mockups was drawn by
`tools/kit.py` from rectangles. Descriptions of the mods are from general familiarity with them plus the linked
pages; the HBM wiki could not be fetched from here (connection dropped), so its entry rests on the repository listing
and on memory of the mod.

| Source | What makes it work | What we take (as an idea) |
|---|---|---|
| HBM's Nuclear Tech Mod | One hand-painted plate per machine: dark steel, visible bolts and seams, hazard stripes round dangerous parts, small needle gauges and coloured tank windows instead of numbers, green-on-black readouts, machine-specific layout so no two screens look alike. Dense but each thing is an *object*. | Materials (plate, bolts, bezels), instruments instead of text, hazard stripes used sparingly, per-machine character. |
| Mekanism | Strict kit: light panel, every slot colour-coded by role (input, output, energy, extra), vertical gauges for gas / fluid / energy with tick marks, progress arrows, side tabs for secondary pages. You learn it once. | Slot role tags, vertical tank and energy columns with graduations, a progress arrow between input and output. |
| Immersive Engineering | Material honesty: screens look like the machine's own materials (wood, steel, blueprint paper), engineering-drawing feel, few numbers. | The screen should look like the same hardware as the block in the world: here, the control consoles. |
| NuclearCraft | Compact item-machine screens with fluid tanks drawn as windows and energy as a side bar; consistent across dozens of machines. | The item-machine pattern (fabricator, reprocessor, separator, RTG) as one template. |
| IndustrialCraft 2 | The classic: grey plate, a red energy bolt bar, progress arrow. Instantly legible. | Energy always in the same place with the same shape. |
| Create | Brass and wood, soft bevels, warm palette, icons with tooltips rather than labels. | Bevels and warmth; tooltips carry the detail. |
| Real benchboards (GE / Westinghouse era) | Painted steel boards (pale green or beige), **vertical edgewise meters** with cream scales and red pointers, engraved black-and-white laminate nameplates, **annunciator windows** (dark until lit, engraved legend, lit amber / red / white), strip-chart recorders on green-ruled paper, **mimic bus lines** showing the flow path, handswitches with engraved positions and red / green lamps, demarcation lines round functional groups. NUREG-0700 asks for redundant coding (never colour alone), consistent colour meaning, zone markings on meter scales and "dark board" (nothing lit when all is well). | Edgewise meters with zone bands, annunciator windows, nameplates, mimic lines, selector switches, demarcation lines, dark-board rule. |

Links:

* HBM's NTM repository, GUI texture folder (one image per machine, grouped by kind: `gauges`, `reactors`, `processing`, `storage`...): https://github.com/HbmMods/Hbm-s-Nuclear-Tech-GIT/tree/master/src/main/resources/assets/hbm/textures/gui
* HBM's NTM releases (note on replacing pixel gauges with smooth ones): https://github.com/HbmMods/Hbm-s-Nuclear-Tech-GIT/releases
* HBM's NTM wiki (RBMK console page; not reachable during this survey): https://nucleartech.wiki/wiki/RBMK_Console
* "NTM Dark Mode" community retexture (shows how much of the look is palette): https://www.curseforge.com/minecraft/texture-packs/ntm-dm/install
* Mekanism machine configuration tutorial (side tabs, colour-per-role): https://wiki.aidancbrady.com/wiki/Tutorials/Machine_Configuration
* Custom Machinery docs, Mekanism-style GUI elements (chemical, heat, energy, bar elements as a kit): https://frinn.gitbook.io/custom-machinery-1.21/creating-custom-machines/machine-gui/chemical-element-mekanism and https://frinn.gitbook.io/custom-machinery-1.21/creating-custom-machines/machine-gui/energy-element
* "Engineers GUIs" (vanilla screens in the Immersive Engineering style): https://www.curseforge.com/minecraft/texture-packs/engineers-guis
* Immersive Engineering: https://www.curseforge.com/minecraft/mc-mods/immersive-engineering
* NUREG-0700 Rev. 3, Human-System Interface Design Review Guidelines: https://forms.nrc.gov/docs/ML2016/ML20162A214.pdf
* NUREG-0700 Rev. 2 (control room design reviews, coding and highlighting sections): https://www.nrc.gov/docs/ML0217/ML021700337.pdf
* Turkey Point human factors manual (meter scale details, zone markings): https://www.nrc.gov/docs/ML2015/ML20155A183.pdf
* ISA-18.1 annunciator sequences (preview): https://webstore.ansi.org/preview-pages/ISA/preview_ISA+18.1-1979+(R2004).pdf
* Westinghouse main control room annunciators (windows, first-out, status windows): https://westinghousenuclear.com/data-sheet-library/main-control-room-annunciators/
* TM 5-810-15 (vertical edgewise indicators, strip and circular chart recorders): https://buildingcriteria2.tpub.com/ufc_3_430_02fa/ufc_3_430_02fa0117.htm

## 3. Design direction: "benchboard"

The screen is a piece of the plant's own control board: a painted steel plate with instruments let into it. Three
rules:

1. **A value lives in an instrument.** Numbers sit in black readout windows; anything with a range gets a scale;
   anything with a state gets a lamp or an annunciator window. Bare text on the plate is only ever a label.
2. **Dark board.** With the plant healthy the screen is quiet: unlit windows, cream digits. Colour appears only when
   something has a status, and it always comes with a mark and a word (the existing rule, kept).
3. **Same hardware as the world.** Gauge faces, pointers and bezels use the colours of the in-world panel instruments.

### 3.1 Palette

Two candidates. A is the recommendation. `mockups/pump-palette-a-vs-b.png` shows both on the same screen.

**A, "gunmetal"** (dark green-grey steel, the colour family of the consoles' apron and kick plates). A drop-in for the
existing tokens: every one of the 60 text pairs `GuiStyleTokenTests` checks stays at or above 4.5:1 (computed with the
same WCAG formula in `tools/kit.py`; worst case ALARM on a hovered control, 4.53).

| Token (`BwrStyle`) | Now | Proposed A | Note |
|---|---|---|---|
| `PANEL` | `#12161C` | `#262C29` | the plate |
| `SURFACE` | `#1A2028` | `#2D3430` | sub-panel |
| `RAISED` / `_HOVER` / `_PRESSED` | `#252D38` / `#2E3844` / `#161B22` | `#303733` / `#343C37` / `#1C211E` | button caps; the raised look comes from the bevel, not from a lighter fill |
| `INSET` | `#0C0F13` | `#0B0E0C` | readout glass, wells, slots |
| `TITLEBAR` | `#1B2D42` (blue) | `#1A1F1C` | title rail, tag labels |
| `BORDER` / `BORDER_STRONG` / `RULE` | `#3A4552` / `#66768A` / `#2C3540` | `#4A544E` / `#7A867F` / `#39423D` | |
| `TEXT_PRIMARY` / `SECONDARY` / `DISABLED` | `#EDF1F5` / `#AAB5C2` / `#939EAB` | `#F0EEE2` / `#B4BBB2` / `#9BA39C` | warm white, like the gauge card |
| `ACCENT` | `#80C4FF` (blue) | `#E6DDB8` (engraving cream) | blue stops meaning "heading" and is left for INFO and water |
| Status NORMAL / CAUTION / ALARM / INFO | `#62D690` / `#F2B93B` / `#FF7B7B` / `#6FBAFF` | unchanged | |
| `PRIMARY`, `DANGER` | `#1F63A8`, `#A33030` | `#1F5F9E`, `#A02C2C` | white text 6.6:1 and 7.3:1 |
| new `BEVEL_LIGHT` / `BEVEL_DARK` | | `#5C6861` / `#121513` | 1 px edges |
| new `PLATE` / `PLATE_INK` | | `#DAD6C4` / `#1C1C1A` | engraved nameplate, 11.7:1 |
| new `FACE` / `INK` / `POINTER` / `DEMAND` / `BEZEL` | | `#E9E5D4` / `#202020` / `#D03010` / `#1B6FE0` / `#23282C` | copied from our own in-world gauges |
| new fluid colours | | water `#3F8FD8`, steam `#C9D3D8`, oil `#B98A2E`, energy `#E8C53A` | tank columns only, never text |
| new `HAZARD` | | `#E2B714` on `#15140F` | scram and abort only |

**B, "board green"** (pale green-grey paint `#A7B3A4`, black legends, black instrument cut-outs: the real GE-era look
and a match for the light in-world panel paint). More striking and more "real plant", but it is not a drop-in: status
colours cannot be text on a light plate (ALARM red on it is 1.15:1), so every coloured word must move into a dark
window, and the token test's pair table has to be rewritten around that rule. See `mockups/widget-kit-palette-b.png`
(the washed-out status words at the bottom right are that problem, left visible on purpose).

### 3.2 Materials

* Plate: flat fill with a 1 px light edge top-left and dark edge bottom-right. Sub-panels are the reverse (recessed).
* Four slotted screws on the window (5 x 5 px), none on sub-panels (noise).
* Title on a cream engraved nameplate in capitals, on a dark title rail. Tabs are small plates on the same rail; the
  selected one is the lit cream one.
* Group heading: a dark tag with cream capitals and an engraved demarcation line running to the card edge.
* Hazard stripes only round the scram, abort and other irreversible controls (and, optionally, under the reactor
  panel's title rail).
* No dirt, rust or scratches: at 1 px per GUI pixel they read as noise and they would cost draw calls. An optional
  faint plate texture is item 8.

### 3.3 Typography

Vanilla font at whole scales only (unchanged). Capitals for anything engraved (nameplates, tags, annunciator windows,
switch positions); sentence case for row labels and help; digits in readout windows right-aligned; headline numbers
in drawn seven-segment digits (5 x 9 px per digit, doubled for the two or three numbers that matter on a screen).
Units are engraved beside the window, never inside the value string.

### 3.4 Widget kit, mapped onto the style package

`mockups/widget-kit-palette-a.png` shows every widget. "Reskin" means the screens do not change at all.

| Widget | Looks like | Where it goes | Kind |
|---|---|---|---|
| Panel frame | bevelled plate, screws, nameplate title rail | `Ui.panel` | reskin |
| Sub-panel | recessed plate, tag label, demarcation line, optional summary lamp | `Ui.card`, `Layout.Card` | reskin |
| Readout row | label, black window with the value, unit beside; lamp inside the window when the row has a status | `Layout.ValueRow` | reskin |
| Status lamp | 7 x 7 lens in a black collar, the existing silhouette kept as a dark mark on it | `Ui.statusIcon` | reskin |
| Annunciator window | dark tile with dim legend; lit in the status colour with black legend | `Layout.Chip` restyled, plus a new `Layout.tiles(...)` row | reskin + new element |
| Bar graph | LED-segment trough with quarter ticks | `Layout.Meter` | reskin |
| Edgewise meter | cream scale in a black bezel, zone bands, red pointer, blue demand bug; horizontal and vertical | new `Layout.gauge(...)`, new `Ui.edgewise` | new element |
| Seven-segment display | caption and unit engraved above, big digits on glass | new `Layout.display(...)`, new `Ui.sevenSegment` | new element |
| Tank / fluid / energy column | sight glass with graduations, coloured by content | new `Layout.column(...)` | new element |
| Round dial | cream face, 270 degree sweep, zone arc, red needle | new `Ui.dial` | new element (hardest: arcs) |
| Strip-chart recorder | green-ruled paper, one or two pens | new widget with a client-side history buffer | new element |
| Mimic line | source plate, pipe with arrow, pump or valve symbol, destination plate | new `Layout.mimic(...)` | new element |
| Push-button | bevelled cap in a black collar; secondary, primary, danger as now; optional lamp in the cap | `BwrButton.renderWidget` | reskin |
| Scram guard | danger cap inside a hazard-striped frame | `BwrButton` variant `GUARDED` | reskin + flag |
| Selector switch | engraved positions side by side, the selected one raised with a cream pointer bar | new `BwrSelector` widget | new widget |
| Tabs | plates on the title rail | `BwrTab` | reskin |
| Text field | readout window with a caret; invalid = alarm frame and mark | `BwrEditBox` | reskin |
| Slot | deeper recessed well; optional 2 px tag under it: blue = takes items, amber = gives items | `Ui.slotWell` (+ tag argument) | reskin |
| Progress arrow | fills left to right between feed and product slots | new small element | new element |
| Tooltip | black plate, cream hairline border | tooltip colour event | reskin |
| Scrollbar, slider | trough and knob in the same bevels | `BwrScreen.renderScrollbar`, `FractionSlider` | reskin |

A reskin-only pass (the rows marked "reskin") touches `BwrStyle`, `Ui`, the `render` methods of six `Layout`
elements, `BwrButton`, `BwrTab`, `BwrEditBox`, `FractionSlider` and `BwrScreen`, and restyles all 31 screens at once.

## 4. Mockups

Each is drawn at the screen's real GUI size and enlarged 3x, next to today's GUI-scale-3 shot. Values are the ones in
the current shots. Script: `tools/mockups.py` (Python + Pillow; `tools/kit.py` holds the primitives and tokens).

| File | Shows |
|---|---|
| `mockups/reactor-panel-side-by-side.png` | Reactor control panel, 384 x 224, normal operation |
| `mockups/reactor-panel-alarms-side-by-side.png` | The same in the check's alarm state: lit annunciator row |
| `mockups/pump-side-by-side.png` | RHR / LPCI pump panel, 392 x 208 |
| `mockups/fuel-fabricator-side-by-side.png` | Fuel fabricator, 416 x 224 |
| `mockups/widget-kit-palette-a.png`, `-b.png` | The whole kit in both palettes |
| `mockups/pump-palette-a-vs-b.png` | Palette A against palette B |
| `mockups/*-proposed.png` | The proposed screens on their own |

What changed in each, and what it needs:

* **Reactor panel.** An annunciator row (SCRAM, POWER, PRESS, LEVEL, PERIOD, CLAD T, ACCUM) lit from the same
  conditions that colour rows today, so no new server data. Power and pressure as seven-segment headline displays.
  Level on an edgewise meter with zone bands. The other twelve readings in window rows. Scram behind a hazard guard,
  then Reset, then the rod group, then the vessel group, separated by demarcation lines. The plant mode moves to a
  tile on the title rail. Same size as today.
* **Pump panel.** A RUNNING / STOPPED window, actual and target speed as displays, one speed meter with the actual
  pointer and the target bug, a mimic of where the water comes from and goes (from fields the menu already has), and
  the four cycle buttons replaced by selector switches that show every position. Needs: either the selector sends
  the existing cycle command until the wanted position is reached, or each menu gets a "set position" command.
* **Fuel fabricator.** In / out tags under the slots, a progress arrow between feed and product, the product in its
  own window, LED progress bars, energy as a full-height column. The slots stay where the menu puts them.

Known liberties in the mockups: item icons and the pump symbol are stand-ins; the dial and the pump circle were drawn
with Pillow's ellipse, which in the mod means arc fills or a sprite; the mockup font is the vanilla one at 1 px per
GUI pixel without the game's shadow or smoothing.

## 5. Change list (pick, strike, edit)

Effort: **S** up to half a day, **M** one to two days, **L** three to five days, for one agent, including the
screen check passing. Items marked (reskin) change no screen class.

### A. Global look

1. **Palette A "gunmetal"**: replace the blue-slate tokens with the green-grey steel set of 3.1 (reskin). S
2. **Palette B "board green"** instead of 1: light painted board, black legends, colours only inside dark windows; needs the contrast pair table reworked. L
3. **Panel frame**: bevelled plate, four screws, title in capitals on a cream nameplate, dark title rail (reskin). S
4. **Sub-panels**: cards become recessed plates with a tag label, a demarcation line, and an optional lamp that shows the worst status of their rows (reskin). S
5. **Hazard stripes**, reserved for scram, abort and irreversible controls; optional stripe under the reactor panel's title rail. S
6. **Engraved capitals** for nameplates, tags, windows and switch positions; row labels stay sentence case (today `Ui.sentence` turns every capital label into sentence case). S
7. **Tooltips** as black plates with a cream border. S
8. **Faint plate texture** (one tiled sprite under the panel: brushed or speckled steel). Optional; the only item that adds a texture. M

### B. Widgets

9. **Readout windows**: every value row puts its number in a recessed black window, unit beside it, status lamp inside (reskin). S
10. **Lamps** instead of flat status icons: lens in a collar, the circle / triangle / diamond / square marks kept (reskin). S
11. **LED-segment bars** for every progress and fill bar (reskin). S
12. **Edgewise meter** element, horizontal and vertical, with zone bands, pointer and demand bug, in the in-world gauge colours. M
13. **Seven-segment headline display** element for the one to three key numbers of a screen. M
14. **Annunciator windows**: a row-of-tiles element, dark until lit. Optional extra: a newly lit window flashes until clicked (acknowledge). M
15. **Push-button caps**: bevel, black collar, flat look when disabled, optional lamp in the cap for held states such as "AC pump on" (reskin). S
16. **Scram guard**: hazard-striped frame round the scram and abort buttons. S
17. **Selector switches** replacing buttons whose label is the current state (pump run, control source, suction, mode, inlet mode, turning gear, heat only, conditioner): all positions visible, the current one raised. M (L if menus need new "set" commands)
18. **Tabs as plates** on the title rail, selected one lit (reskin). S
19. **Slot wells** with a deeper bevel and in / out tags (S); ghost icons in empty machine slots showing what goes there (M). S / M
20. **Progress arrow** between input and output slots of item machines. S
21. **Tank / fluid / energy column** element with graduations, coloured by content. M
22. **Round dial gauge** element (turbine rpm, condenser vacuum, oil pressure). L
23. **Strip-chart recorder** element: a trend of one or two readings over the last minutes, kept on the client while the screen is open. M
24. **Mimic line** element: source, pipe, pump or valve symbol, destination, coloured by content and state. M
25. **Text fields** as readout windows; an invalid entry gets an alarm frame and mark (reskin). S
26. **Slider** restyled as a scale with a knob (`FractionSlider`). M
27. **Scrollbar** in the same bevels, with a visible "more below" cue. S

### C. Per screen

28. **Reactor panel** as mocked up: annunciator row, power and pressure displays, level meter, grouped buttons, mode tile (needs 12, 13, 14, 16). M
29. **Reactor INFO tab**: groups as sub-panels with window rows; comes with the reskin, plus trimming the footnote text. S
30. **Pump panel** as mocked up, for all six pump kinds (needs 12, 13, 17, 24). M
31. **Terry turbine**: same pattern as the pump, with a steam side and a water side mimic; the PORTS tab as a lamp list. M
32. **Fuel fabricator** as mocked up (needs 19, 20, 21). M
33. **Reprocessing plant, isotope separator, RTG, large RTG**: the same item-machine template as the fabricator (arrow, tags, energy column, product windows). M
34. **Turbine modules (HP, LP, generator)**: rpm dial or meter, shaft power display, the auxiliaries tab as annunciator windows (lube oil, bearing temperature, vibration, winding, hydrogen) over the readings. L
35. **Oil tank, oil filter, conditioner, shaft pump, cooling skid**: oil level column, filter life bar, AC / DC pump as lamp buttons, one template for the five. M
36. **Water inventories** (condenser, cooling tower and pumps, condensate tank, suppression tank, spent fuel pool, RHR heat exchanger): tank columns for the inventories, a vacuum gauge on the condenser, the heat exchanger as a two-stream mimic. L
37. **Turbine valve**: stem position on an edgewise meter (requested bug against actual pointer). S
38. **Service screens** (SLC tank, ADS, relief valve, discharge port): structured rows, a tank column for the boron tank, lamps for valve states, selectors for division and control source. M
39. **Crane, stud tensioner, new fuel elevator, refuelling floor and bridge**: state as a window, progress as LED bars, the button grids grouped by what they move. M
40. **Fabrication desk**: recipe list as plates, have / need in windows, clearer missing-materials state. S
41. **Panel configuration screens** (`panel/client` ConfigScreen, BindScreen, mimic screens): move to the new tokens so they match. S
42. **Guide book**: leave as paper; optionally give the cover the same steel-and-nameplate look. S

### D. Usability problems seen in the current screens

43. Reactor: the "Scram ac..." chip is cut off beside the mode word. Give it a window (item 14) or its own line. S
44. Reactor: a row label is cut ("Peak cla...") as soon as its value gets a status icon. Reserve the icon's room. S
45. Reactor: "All in (00)" and "All out (48)" show numbers nothing explains. Label them (notch) or move them to the tooltip. S
46. Title cut off ("TX-10 Style HP Tur...") when a status chip and three tabs share the title bar. Shrink the chip to a lamp or move the tabs below the rail. S
47. Pump: the connection line is cut ("Suction piped, discharge connected..."). Two lines, or the mimic (item 24). S
48. Buttons whose label is a state ("Controlled from this panel", "Taking water from the pool", "Heat only: off", "Turning gear: ON") do not say what a click does. Selectors (item 17), or "Control: panel" with a change arrow. S
49. A machine that has not reported shows live-looking zeros ("0.0 %", "0.0 C", "0 FE") and the same waiting message twice. Show "---" in dimmed windows and say it once. S
50. Unbuilt condensate tank shows "0 kg", "0 kg", "0.0%", "0 C". Same fix as 49. S
51. Numbers are formatted five ways ("1612.4 kg/s" beside "28,000 kg/s", "2204.6 MW", "1,522.40", "86,400.00 kg", "21,300.00 ppm"). One formatter: thousands separators always, three to four significant figures. M
52. Several values are sentences in one cell ("62.0 % left, 5.5 psid", "running: 30 % of th...", "engaged, ove...", "2 | OPEN command", "4,200 kg, 13.0 C"), and get cut. Split into rows or two windows. M
53. The same fact shown twice: "Attached" in the title and the footer; "Turning gear off" row above a "Turning gear: off" button; "State running" above "Conditioner: ON"; "A in service" twice on the oil filter. Remove one of each. S
54. Walls of instructions inside the panel (HP turbine "Connections", tank building steps, conditioner piping, generator notes, floodlight hint) take up to a third of a screen. Move them behind a help button or tooltip, or link the guide page. M
55. Oil filter: the slider label is cut ("Transf...") and so is "B: empty, o...". Shorter labels, wider column. S
56. Fabricator, reprocessor, separator: slot captions nearly touch ("Uranium Steel", "Fuel Depleted"). Abbreviate, or respace the slots (a menu coordinate change). S / M
57. Fabrication desk: "SHORT" is jargon for "materials missing", and it repeats "Not enough materials" below. One clear message. S
58. RHR heat exchanger: the port colour key is a sentence at the bottom ("Red and amber: tube side..."). Put a colour tag on each card instead. S
59. Stored energy is a bare number with no capacity on the pump, tensioner and conditioner screens, so it cannot be drawn as a level. Sync the capacity (a menu field). M
60. Temperatures are written "38.4 C" without the degree sign. Use the degree sign wherever the display-unit helper prints a temperature. S
61. Disabled buttons differ from enabled ones only by slightly dimmer text. Make them flat and unbevelled (part of 15). S
62. The reactor map legend reads "0 % ... 100 %" without saying of what. Add "Relative power" (and "Rod position" on the RODS tab). S
63. Spent fuel pool: the rack list ends mid-row ("Rack 6" half visible) with a thin scrollbar as the only hint. Clip on whole rows and show the cue of item 27. S
64. Suppression tank: "Inlet mode: spray" plus two buttons of which one is always disabled. One selector. S
65. Large empty areas on the SLC, feed and absent pump variants, the stud tensioner and the new fuel elevator: the panel keeps the height of its fullest variant. Let the panel shrink to its content, or use the room for a trend (item 23). S

### Rough totals

* Reskin core (1, 3 to 7, 9 to 11, 15, 16, 18, 19 tags, 25, 27): about 4 to 5 days. Restyles every screen with no screen class touched.
* New instruments (12, 13, 14, 17, 20, 21, 24): about 9 to 11 days.
* Three flagship screens as mocked up (28, 30, 32): about 5 days on top of the instruments.
* Quick usability fixes (the S items of section D): about 5 days.
* **Recommended first package** (the four lines above): about 4 weeks of one agent.
* Everything on the list, without palette B: about 11 to 13 weeks. Palette B instead of A adds about a week.

## 6. Risks

**Tests that will notice.**

* `GuiStyleTokenTests` (GameTest): every pair in `BwrStyle.textPairs()` at 4.5:1 and `graphicPairs()` at 3:1; at
  least 50 pairs; spacing and the sizes `CONTROL`, `TITLE_BAR`, `TAB`, `METER`, `WINDOW_MARGIN`, `ROW` are multiples
  of 4; every status keeps a distinct shape and word; `TITLE` is bold, `HEADER` is upper case, `DISPLAY` is larger
  than body. Palette A passes as computed; new pairs (ink on plate, ink on lit window, pointer on scale) should be
  added to the tables. Palette B needs the tables restructured.
* `GuiScreenCheck` (`-PbwrGuiScreenCheck`, 149 states, scales 2, 3, 4, plus 320 x 240 and 427 x 240): no widget,
  panel or slot outside the window; no two widgets overlapping; no widget over a slot; every string drawn through
  `Ui.text` inside the panel; no body scrolling at the real scales or at 427 x 240; every enabled control reachable
  by Tab with a tooltip and a narration title; tabs activated by Space. It does not compare pictures, so a pure
  reskin cannot fail it, but: taller instruments (displays, meters, tile rows) add height and the reactor panel is
  already at the 224 px ceiling of the 320 x 240 floor; selector switches must be real focusable widgets with
  tooltips; scenarios find controls by their label text (for example `click(screen, "AUXILIARIES")`), so renamed or
  capitalised labels must keep the lookup string; seven-segment digits are fills, so the text probe and the screen
  reader do not see them unless the element also reports its value.
* `GuiPerformanceCheck`: the reactor panel must draw in 0.8 ms a frame, and with `bwr.guiPerformancePixels` the
  batched and the legacy drawing paths must give identical pixels. Bevels, screws and windows add fills (cheap, same
  batch), but every new primitive must draw the same on both paths. Inside a batch all text is drawn after all
  fills, so nothing may be filled over text (lit windows are fine: fill first, legend after). A sprite (`blit`) is
  drawn immediately and so lands *under* the batched fills: fine for a background plate (item 8), not for a dial
  face over a card (item 22), which needs arc fills or a batch break.
* Menu changes (selector "set" commands in 17, energy capacity in 59, slot positions in 56) touch the menu classes
  and their packets, and with them the server-side GameTests of those menus.

**Translations.** The machine screens are still English literals (about 170 `Component.literal` sites; only the
status and chat reports use the `en_us.json` catalog checked by `tools-audit-translations.py`). Short engraved
legends ("PRESS", "CLAD T", "SHUTDN") are abbreviations that do not translate well and windows have fixed widths,
so legends should be chosen with room to spare and each window needs the full wording in its tooltip. Upper-casing
must use `Locale.ROOT` (as `Ui.styled` does). If the screens are made translatable later, capitals should be applied
by the style, not baked into the strings.

**Accessibility.** Status keeps colour + mark + word. Zone bands on meters are red / amber / green on cream, which
red-green colour-blind players cannot tell apart: the bands need position to carry the meaning (low end, high end)
and the row's lamp and word remain the signal. Measured: black legend on lit windows 7.3:1 to 10.3:1; pointer on
scale 4.0:1 and demand bug 3.8:1 (graphics, 3:1 required); frame on plate 3.8:1. One convention to decide: real US
plants light **red for running / open** and green for stopped / closed, the opposite of this mod's "green is
normal". Recommendation: keep the mod's meaning everywhere and never use red for "running". Flashing windows
(item 14) should be slow and stop on acknowledge, with an option to disable.

**GUI scale and small windows.** Everything is whole-pixel fills, so it is crisp at scales 1 to 4. At scale 1 a
5 px screw and 1 px bevels are barely visible (harmless). At the 320 x 240 floor the panel shrinks to 320 wide and
the split layouts stack: the new elements need a narrow form (a display falls back to a window row, a tile row wraps
to two lines, a selector with three long positions falls back to a cycle button). The mockups are drawn at the full
widths only (384 to 416), not at the floor.

**Look-and-feel risk.** The current style was built for legibility and passed an audit on it. Each instrument that
replaces a number must still show the number (the mockups do). Hazard stripes, screws and lit tiles lose their
meaning if they are used everywhere, hence the rules in 3.2.

**Assets and licences.** Nothing from another mod is used. The mockups read the vanilla font from the local game jar
at render time; the font file is not in the repository. If item 8 or a dial sprite is built, the texture must be
drawn or generated by us and listed in the asset audit (`tools-audit-assets.py`).

## 7. Not done in this phase

* No mod code changed; nothing built in-game. The mockups are pictures from a script, not screenshots.
* Only three screens are mocked up; the other 28 are covered by the kit sheet and the list.
* Narrow (320 x 240) forms of the new elements are described, not drawn.
* The HBM wiki pages could not be opened from here, so that reference rests on the repository listing and memory.
