# A65: radwaste system (design note)

Nothing here acts on the plant by itself. Every transfer, sample, recycle, discharge, fill and compaction is something the player (or a program) orders.
A plant that builds none of these blocks behaves exactly as before: the only edit to existing code is that the RWCU reject path may also end at a collector tank.

## 1. What exists today
- `SpentResinItem` (id `spent_resin`, the spent RWCU nanofilter element) carries `ActivityBq`; carried in a pack it is a gamma source (`CoolantChemistry.GAMMA_WATTS_PER_BQ` = 4e-13 W/Bq, a Co-60 figure).
- `RwcuPumpBlockEntity` can send a reject stream to a Condensate Storage Tank or condenser; the reactor water's crud concentration and specific activity (`CoolantChemistry`) are known there.
- Machines with water flanges are `ProcessAssembly` blocks; `PipeTopology` finds what a pipe run reaches, and `WaterLineNetwork.inlet` delivers to any end whose port is `WATER_SUCTION`. 1 mB = 1 kg water.
- `OffGasSystem` keeps a running count of Bq sent up the stack (`totalStackBq`). `RadiationSources.emit` / providers feed the survey meter and area monitors (3.6e6 x 0.0031 m2/kg x W / 4 pi d2 x transmission, about 13 mSv/h per curie of Co-60 at 1 m).
- `BigMachineBlock` + `BigLayout` give real-size multiblocks. `docs/A64-DRY-CASK-DESIGN.md` is the template for a placeable block that carries a load.

## 2. The activity inventory (core: `dev.bwr.core.radwaste`)
Everything radioactive is an `ActivityBank`: becquerels in eight groups. Corrosion-product waste is a mix, so it decays with a mixed half-life, and the gamma power changes with the mix.

| Nuclide | Half-life | Gamma MeV/decay | Share of fresh crud Bq | Approx. effluent limit Bq/L (10 CFR 20 App. B table 2 order) | Resin removal |
|---|---|---|---|---|---|
| I-131 | 8.02 d | 0.38 | 2 % | 37 | 0.90 |
| Fe-59 | 44.5 d | 1.18 | 5 % | 370 | 0.99 |
| Co-58 | 70.9 d | 0.98 | 10 % | 740 | 0.99 |
| Zn-65 | 243.9 d | 0.58 | 10 % | 185 | 0.99 |
| Mn-54 | 312 d | 0.84 | 20 % | 1110 | 0.99 |
| Cs-134 | 2.07 y | 1.55 | 5 % | 33 | 0.90 |
| Co-60 | 5.27 y | 2.50 | 38 % | 111 | 0.99 |
| Cs-137 | 30.2 y | 0.56 | 10 % | 37 | 0.90 |

- Shares follow the usual BWR crud inventory (Co-60 and Mn-54 lead, Zn-65 from brass-free plants lower, Cs and I from fuel leakers). Gamma power per Bq at the fresh mix is the mod's existing 4e-13 W/Bq, so a new waste package reads exactly like the resin item it came from; afterwards each group decays with its own half-life and its own gamma energy.
- **Game time.** One Minecraft day (24000 ticks) is one day of decay (72 x real time). Iodine and iron are gone in a few play hours, Co-60 stays for good.
- Limits are rounded game inputs, not a licence. A discharge is judged by the sum-of-fractions rule, sum(C_i / limit_i) <= 1, at the sample tank, undiluted.

## 3. Liquid flow (what the player builds)
1. **Collector tank** (`radwaste_collector_tank`): 45 m3 (the ABWR HCW collector tank class; real equipment-drain and floor-drain collector tanks are 10 to 500 m3). Inlet flange takes water pipes from anything the player pumps: RWCU reject (the pump's reject tee may end here and then carries the reactor water's crud activity and ions), suppression pool or hotwell letdown (a pump onto a pipe; those have no chemistry model, so untagged inflow is **drain water**: 3.7e3 Bq/kg of the crud mix, 20 ppm ions). It also takes water from any fluid handler. Outlet flange to the filter skid.
2. **Filter / demineralizer skid** (`radwaste_filter_demineralizer`): 20 kg/s, 20 kW (FE), suction from the collector, two outlets: clean water to the sample tank and a resin sluice line. A replaceable **prefilter cartridge** (item, 20 t of water, 50 % of the particulate groups Co/Mn/Fe/Zn) in front of a bed of up to 8 charges of **ion exchange resin** (item, 100 L each, 400 g of ionic capacity each, game-scaled from about 7.6 kg real so a charge treats 20 m3 of drain water). Removal per group is the table above, fading over the last fifth of the capacity; an empty skid removes nothing. The skid starts and stops only when told. Activity goes onto resin/cartridge. **Sluice** sends the resin bed as slurry to the spent resin tank; the used prefilter comes out as an item.
3. **Sample tank** (`radwaste_sample_tank`): 18 m3. **Sample** takes a grab sample: concentration in Bq/kg and uCi/mL, percent of the limit, conductivity, with its day; it is marked stale if water has been added or drawn since. **Recycle** pumps (10 kg/s) through the recycle flange to a Condensate Storage Tank or condenser (residual Bq is only tallied: the condensate system keeps no activity). **Discharge** pumps to the discharge canal, unless the model's discharge flange is piped to a collector tank, which makes it another pass (not a release); every kilogram and Bq is added to the tank's **release ledger** (total Bq, kg, batches, and the Bq and number of batches that left above the limit). Nothing stops a discharge above the limit; the ledger and the readout say so.

## 4. Solid flow
- **Spent resin tank** (`spent_resin_tank`): 38 m3 of resin slurry (the ABWR tank is 50 m3). Takes the skid's sluice line, and `SpentResinItem` by hand (each RWCU element is 20 L). It decays like everything else.
- **HIC dewatering station** (`hic_dewatering_station`): hold an empty **high-integrity container** (item, 3.4 m3 = 120 ft3, the common 8-120 size; filled to 90 %) in the bay. **Fill** draws slurry through the resin line from the spent resin tank at 20 L/s (2 kg of free water per litre of resin). **Dewater** (10 kW, 600 s) pumps the free water out through the decant flange back to the collector tank (1 % of the activity goes with it). **Take** gives the HIC item; a HIC not dewatered is marked so.
- **Drum compactor** (`waste_drum_compactor`): takes **dry active waste**: items in the item tag `bwr:dry_active_waste` (the damaged LP blade section, the wrecked hood, spent prefilter cartridges; datapacks may add more) and any stack carrying `ActivityBq`. Each item is 20 L loose; compaction 4:1 gives 5 L, so a 208 L drum holds 32 (game-scaled: real is about 160 packs). An item adds its own activity, or a nominal 3.7e7 Bq (1 mCi) if it has none. 22 kW, 40 ticks per item, only while switched on. Drums are loaded empty into the bay and taken out when the player says.
- **Waste drum** and **high-integrity container** are placeable blocks (and items). A filled one carries its activity bank, litres/items, free water, the fill day and a description in a data component `bwr:waste_load`, shows them in the tooltip, decays with game time without any ticker (the stamp is the reference), and is a gamma source in the radiation field through a registered provider (drum transmission 0.25, steel plus compacted waste; HIC 0.15, thick polyethylene plus resin and water). A broken filled drum or HIC drops itself with its load; an empty one is the plain item.
- Shielding is the player's job: concrete blocks between a HIC and a person reduce the field exactly like any other source.

## 5. Machines, ports, persistence
- Big machines use `BigMachineBlock` with the models agent's real layouts (`docs/A65-MODELS-SPEC.md`, `BigLayout.of("<id>")`): collector 5x7x5 (W x L x H), skid 5x4x4, sample tank 3x6x4, spent resin tank 5x8x5, HIC station 4x5x3, compactor 2x3x2, **HIC 2x2x2** (a `BigMachineBlock` with no flanges). The waste drum is a single block. Water flanges: collector `INLET` (in), `OUTLET`; skid `INLET`, `OUTLET`, `RESIN_OUT`; sample tank `INLET`, `RECYCLE_OUT`, `DISCHARGE_OUT`; spent resin tank `RESIN_IN`, `SLURRY_OUT`, `DECANT_OUT` (not used by any behaviour yet); HIC station `SLURRY_IN`, `DEWATER_OUT`. Item hatches take hoppers or hands: skid `RESIN_FILL` (Ion Exchange Resin Charges, not the spec's nanofilter element), station `HIC_HATCH`, compactor `DRUM_HATCH` and `WASTE_IN`. A role is a suction when it is `INLET` or ends in `_IN`; only `water` ports join water pipes.
- Screens: one gunmetal readout screen (`RadwasteMenu` / `RadwasteScreen`: headline, readings, up to three buttons the machine names), with `gui` check scenarios.
- No tickers except machines that are running (skid, recycle/discharge, HIC job, compactor). Tanks decay lazily from a stored game-time stamp. New NBT keys are written only when non-default.
- CC peripherals `bwr_radwaste_*`, signals in SIGNALS.md, recipes in both tiers, lang, loot, tags, creative tab, guide pages, changelog.

## 6. Stages
A core bookkeeping + unit tests; B items, data component, drum/HIC blocks and radiation provider; C machines, lines, screens; D recipes, lang, loot, tags, tab, peripherals, signals, guide; E GameTests `bwrradwaste`; F gates.

## 7. As built (deviations from the plan above)
- **Lines are direct, not through a fluid handler.** Machine-to-machine transfers (collector to skid to sample tank, sluice to the spent resin tank, resin to the HIC station, decant to the collector) find the machine at the far end of the pipe run with the plant's own pipe survey (`PipeTopology`, loaded chunks only, `RadwasteLines`) and move water, resin and the full per-nuclide activity bank in one call. Only the collector tank's inlet flange is also a NeoForge fluid handler (fill only), so pumps, the RWCU reject and other mods' pipes can put water in; activity rides on the water stack as the data component `bwr:water_activity` (Bq and ions per kg), and only the RWCU reject sets it. Water without it is drain water.
- **The RWCU reject** is told what it carries only when its sink is a radwaste collector tank; every other sink is handed plain water exactly as before. The reject line's circuit survey accepts the collector tank as a third sink kind.
- **Prefilter cartridge** removes 50 % of the particulate groups (Fe, Co, Zn, Mn), fading to nothing over 20,000 kg; it is a disposable item, and a used one is dry active waste carrying what it caught.
- **No power, no work.** The skid, the HIC station (fill and dewater), the compactor and the sample tank's pumps draw FE (20, 10, 22 and 5 kW) and run in proportion to what they get; the sample tank, collector tank and spent resin tank hold FE only where they have a pump.
- **Drums in a pack shine at the carrier**, as spent resin elements already did; the HIC counts the station's bay as a further 10x of shielding.
- **Models adopted** (second step): the layouts, models, blockstates, loot tables and renderer come from the models branch; recipes are mine (the placeholders were removed from `tools-export-a65.py`). The renderer picks the `_loaded` model of the station and compactor from the block entity (no `loaded` block property). The drum and HIC loot tables copy `bwr:waste_load`.
