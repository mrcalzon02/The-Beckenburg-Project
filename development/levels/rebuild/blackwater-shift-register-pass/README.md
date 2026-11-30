# Blackwater shift records office

A turbine load register and closed watch ledger sit on the existing shift-records table. The printed pages show the night shift’s gate changes, meter readings and brief operating notes. The book silhouettes come from the installed asset library. Their worn paper and typed headings carry the work of this room into the existing palette.

| Fitting | Source and scale | Centre in game metres | South-side standing feet |
| --- | --- | --- | --- |
| Open load register | `open_book_mp_1` at 0.76 | (13.19, 0.9455, 25.59) | (13.19, 0, 26.50) |
| Closed watch ledger | `book_mp_3` at 0.85 | (12.43, 0.9455, 25.632) | (12.43, 0, 26.50) |

The two records fit around the original gauges and stock on `Blackwater shift records desk 01`. The bearing deck is at 0.945 m. Eighteen support rays, conformed upper-page checks, original scene intersection checks and the two south-side sightlines passed. The derivative adds 120 collision triangles and 288 render faces. It uses 64 embedded images and retains all 828 parent collision components byte for byte. [Support and placement record](placements.json) · [Editable source](blackwater-shift-register-editable.blend)

| Standing camera | Prop polish parent | Shift register |
| --- | --- | --- |
| Office approach | [Before](../captures/blackwater-shift-register-pass/records-approach-before.png) | [Fitted](../captures/blackwater-shift-register-pass/records-approach-fitted.png) |
| Working face | [Before](../captures/blackwater-shift-register-pass/register-close-before.png) | [Fitted](../captures/blackwater-shift-register-pass/register-close-fitted.png) |
| Side approach | [Before](../captures/blackwater-shift-register-pass/records-oblique-before.png) | [Fitted](../captures/blackwater-shift-register-pass/records-oblique-fitted.png) |

## Named archive review

Set `-Dbeckenburg.review.blackwaterShiftRegister=true` to use the cumulative review. The resource stem `blackwater-shift-register` lives at `org/beckenburg/sites/wld-09/shift-register/`. Both packaging scripts stage the geometry, collision and manifest. The manifest signs the shared layout, door, power and water inputs in addition to the dedicated models. [Resource digests](source-hashes.tsv)

The packaged experiment derived from local checkpoint `0b5e5ef2` and exact standard archive `212d5e49c1634686d62f525e87c5fca36bd21d6ba68a60625834206e069d895c`. Archive `9b2900e87858ca4c45981a766dea1041f48c853fdb419ca331a3816957b2a8cc` resolved the new revision `04e223f196a426d3c685b2d938e8671f6bcb95ece878da57a5e1ffcc53425495-7181a6037fb6edf6`. The existing default, furnishings, site finish and prop polish cases returned their earlier revisions and collision digests. With all review properties active the shift register takes priority. Its network constructor accepts the selected revision and rejects each of the earlier revisions. Clearing the properties restores the prior revisions in order. [Archive experiment](archive-experiment.json) · [Selector matrix](selector-review.tsv)

Both cases passed all 14 door sweeps, the desk and refuge paths in both directions and postures, and the two sightline checks. All six software PNGs, RGB buffers and depth buffers reproduced the isolated prototype results. [Frame digests](captures.tsv)

The ordinary Windows build `e1e529a9cca9b5b0091e5601d6794e8903f2ca5ba9b69f4b3c086ba5ab8bd41f` returned the same five selectors and reproduced all three fitted camera views byte for byte. The named three-seat dam case reached `CLEANSED` with 479 credits and 146 XP. The independent packaged round reached `ABSOLVED`. A local self-contained Windows launcher containing the exact game archive reached Castle Home on an isolated profile. [Ordinary selectors](standard-package-selectors.tsv) · [Blackwater live case](case.tsv) · [Independent round](packaged-full-round.txt) · [Native launcher](native-launcher.tsv)

The matched live RTX aisle traversal measured 288 more submitted triangles and 1 MiB of first-view texture upload. Both releases built 18 first-view mip chains. [Hardware evidence](../../../performance/hardware/2026-11-30-blackwater-records/README.md)

## Rebuild

Use Python with NumPy and Pillow, Java 17 and Blender 5. The atlas tool accepts `--fonts` for the directory holding the Windows Times and Segoe source typefaces.

~~~powershell
& $python tools/bake_blackwater_shift_register.py --output build/blackwater-shift-register-rebuild
& $blender -b --python-exit-code 2 --python tools/build_blackwater_shift_register.py -- --output build/blackwater-shift-register-rebuild
cmd /c build.cmd package
~~~

The authoring commands reproduced the three signed runtime payloads byte for byte. The ordinary Windows regression and three-seat packaging path is `cmd /c build.cmd`. The POSIX archive build is `sh build.sh`. The shaded GPU package uses the same staged resources via `mvn -B -ntp -f gpu-client/pom.xml -Dmaven.test.skip=true package`.

The selector verifier accepts `baseline` or `packaged` followed by a report path. The camera and approach verifier accepts an output path and `before` or `packaged`, using the existing native route review helpers. [Selector verifier](../../../../tools/java/BlackwaterShiftRegisterSelectorReview.java) · [Camera and route verifier](../../../../tools/java/BlackwaterShiftRegisterReview.java)
