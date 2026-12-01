# Greywater cannery refuse

The signed refuse scene now has a local candidate that loads through the ordinary picker. [No-flag dispatch, package and live case proof](../greywater-default-pass/README.md)

Discarded tins now collect beside the seamer. Three open rusted cans sit in the reject pail, with one spent tin on its side and another upright beside it. The workers’ washbasin has three faded return tubs stacked on metal cleats. Two low open pans beside the receiving crates contain old scales and dried residue. The hand-transfer zone, switch approaches and receiving lane stay clear.

| Placement | Floor centre in metres | Nearest measured route gap |
| --- | --- | ---: |
| Dry reject pail beside the seamer | 41.82, 0, 47.27 | 0.690 m |
| Rinsed return tubs beside the washbasin | 22.285, 0, 45.43 | 1.333 m |
| Residue pans beside the refrigerated receiving bins | 59.90, 0, 29.20 and 61.06, 0, 29.23 | 1.972 m |

The metal wear, contained residue and two readable working stencils use one padded 768 × 512 albedo atlas. The final GLB contains 64 images and adds 2,410 static triangles. The signed scene retains its production-equipment buffer and 524 parent collision components byte for byte, with three new static groups. Reimport checked the floor footprints, pail contents, cleat supports, residue contact, collider geometry and nearby overlaps. [Readback](proof.json) · [Signed packet](source-hashes.tsv)

## Matched standing views

- Processing corner and reject cans. [Before](../captures/greywater-refuse-pass/line-wide-before.png) · [Fitted](../captures/greywater-refuse-pass/line-wide-fitted.png) · [Contents closeup](../captures/greywater-refuse-pass/line-close-fitted.png)
- Washbasin and supported return stack. [Before](../captures/greywater-refuse-pass/wash-context-before.png) · [Fitted](../captures/greywater-refuse-pass/wash-context-fitted.png) · [Return stencil closeup](../captures/greywater-refuse-pass/wash-close-fitted.png)
- Refrigerated receiving and contained fish residue. [Before](../captures/greywater-refuse-pass/receiving-context-before.png) · [Fitted](../captures/greywater-refuse-pass/receiving-context-fitted.png) · [Contents closeup](../captures/greywater-refuse-pass/receiving-close-fitted.png)

The seven camera pairs used the standard Windows archive `89ae4582c6347e4e4e6bc370067848b6dc16ce03b1af6caa6acfeb12bdda1e6b`. Parent revision `4d42d17f9a9c90df2b2ecb553e5a6e0f291712d388c8517924c8f5f05254676c-1105c6f4e0edc1c9` and static preview `0af61527caea10c7284effc7b402c9a61369caf5578dab8ee7be174ef0bc3108-1105c6f4e0edc1c9` used the same 880 × 552 cameras and tier III lamp with normal detail enabled. The older archive’s static preview used the signed geometry and collider with the two loose rows omitted from its layout. The route replay passed all 18 routes in both directions and postures, all 16 doors per source, the five working faces, the three affected switch approaches, the cold refuge, the washbasin approach and both west-side tin sightlines. [Matched PNG hashes](gameplay-captures.tsv)

## Exact packaged art and routes

The standard Windows archive `3da15f36590ae26aba6f2849871e20e5f211d54ab1ff70c8895ed2b2a0551e69` carried the five signed refuse resources and the standalone tin byte for byte. The ordinary named selector loaded `0af61527caea10c7284effc7b402c9a61369caf5578dab8ee7be174ef0bc3108-71b299ecd25a6dee`, including both signed loose-tin placements and all nine site finish material roles.

The seven packaged equipment controls matched the earlier depth, RGB and PNG hashes. With the two local tin states cleared in the exact packaged static test, all seven refuse views also matched the earlier static preview. With both tins present, the three seamer views changed and the four wash and receiving views matched. The tabletop closeup shows both loose cans in their supported start poses. [Exact closeup](../captures/greywater-refuse-pass/seamer-loose-packaged.png) · [Exact RGB, depth and PNG hashes](exact-package-readback.tsv)

The named package contains both exact `native_loose` sockets in addition to the full prior socket list, room and portal graph. The native replay passed 16 door checks per source, 18 routes in both directions and postures, five working faces, three switches, two tabletop sightlines, the washbasin approach, the cold refuge and ritual validity.

The named three-seat case reached ABSOLVED with 479 credits and 146 XP. The combined archive also passed the independent full round. [Cannery case](case.tsv) · [Independent full round](packaged-full-round.txt)

The live host accepted the normal focus interaction for each rusted tin. A hunter picked up, rotated and dropped both, and the client received each changed state. A fresh case restored the two authored positions. [Live route](live-route.tsv) · [Clutter interaction receipt](clutter-actions.tsv)


## Loose reject tins

The bottom-origin `level_loose_fish_tin_worn.glb` has a 0.05 m radius and 0.09 m height. Both signed rows name `Greywater can seamer refined 01` as the support, and five probes per pose contact the measured top at Y = 0.894 m. Local runtime sight checks passed from the west-side standing positions. The host-owned mechanism uses this geometry and the two signed poses.

The original packaged tin embedded the full stationary refuse atlas. The current tin uses a dedicated 660 × 258 map with the same four padded source patches and retains the same render hashes. The final model digest is `3c58d7b3a87be589cdf53aa2ba93ea413df3d2c106710891deefe0649080bccf`. Both compact tins passed actual focus, pickup, rotation, drop and next-case reset again in combined Windows archive `212d5e49c1634686d62f525e87c5fca36bd21d6ba68a60625834206e069d895c`. [Original archive image identity](independent-images.json) · [Compact export and hardware check](../../../performance/hardware/2026-11-30-greywater-refuse/README.md) · [Compact tin live interaction](compact-clutter-actions.tsv)

| Socket suffix | X, Y bottom, Z in metres | Yaw in radians | Standing feet |
| --- | --- | ---: | --- |
| A | 41.79, 0.894, 45.335 | 0 | 40.30, 0, 45.335 |
| B | 41.85, 0.894, 46.63 | 1.14 | 40.30, 0, 46.63 |

## Rebuild

The review selector is `beckenburg.review.greywaterRefuse` and resource directory `org/beckenburg/sites/wld-13/refuse/`. The scene stem is `greywater-review`. Bake with Pillow and NumPy, then use Blender 5 to rebuild the signed payload and standalone can. The atlas tool accepts `--fonts` for the Arial font directory. [Editable Blender source](greywater-refuse-editable.blend) · [Runtime camera driver](../../../../tools/java/GreywaterRefuseReview.java)

~~~powershell
& $python tools/bake_greywater_refuse_atlas.py --output build/greywater-refuse-rebuild
& $blender -b --python-exit-code 2 --python tools/build_greywater_refuse.py -- --output build/greywater-refuse-rebuild
~~~

The bake and Blender tools reproduced all five signed runtime inputs and the standalone GLB byte for byte. The camera driver also reproduced all seven final preview PNGs byte for byte.
