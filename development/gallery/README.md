# Shared development gallery

Published on the project's [GitHub Pages site](https://mrcalzon02.github.io/The-Beckenburg-Project/beckenburg-development-gallery.html).

The concept-art gallery remains on the project landing page. This linked gallery
indexes original development PNGs from previews, captures, screenshots and rough
blockouts without moving, repainting or replacing their bytes. It includes image
type labels, search, filtering, pagination, full-resolution links, GitHub history,
dimensions and SHA-256 metadata.

After every new map/model screenshot:

1. Save the actual PNG in a development `previews`, `captures` or `screenshots`
   folder. Give controlled fixtures and studio images honest names/captions.
2. Run `python tools/build_development_gallery.py` and `--check`.
3. Commit the PNGs, root gallery HTML and `development/gallery/index.json` with
   the implementation; reconcile and push main without force.
4. Run **Development Pages staging** for the verified `main` commit. Its
   default dispatch validates the artifact. Select `publish` once the repository's
   Pages publishing source is GitHub Actions and the deployment is authorized.
5. Read the `published-pages-verification` artifact. The deployment check verifies
   every staged HTML and CSS file, the gallery index and a bounded media sample.

The staged site keeps the original image index and serves gallery PNGs and videos
from immutable GitHub commit URLs. The Pages archive must stay below 1 GB. The
staging receipt binds every staged document to the checked-out commit and the
verifier checks the published bytes against it.

For full readback, download `pages-readback-receipt` from the deployment run and
run `python tools/verify_development_gallery.py --staged-receipt pages-readback.json`
from the deployed commit. This checks every PNG header and dimensions, all video
hashes, and full PNG hashes for the worklight, defect and Hollow Creek evidence
batches. Add new evidence to the full-hash list as work advances.
