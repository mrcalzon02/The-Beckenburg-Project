# Morrow Point Keeper entrance and sitting room

The entry's bench, boot rack and clothing trunk give the keeper somewhere to change and store outdoor clothes. The sitting room has two armchairs angled toward the same table and a sideboard for household storage. The [placement record](placements.json) lists the original asset IDs and hashes, world positions, support bounds and route clearances.

The seats use the high backrest of each actual model to establish the front. Both chair fronts align with the table and the entry bench faces its changing aisle. The clothing trunk was moved clear of the boot rack's working position. Every piece has a native collision footprint, four measured support samples and a supported standing approach. The original source meshes and native records remain available in the baseline packet.

The named map review is `-Dbeckenburg.review.morrowEntryFurnishings=true`. The [runtime probe](../../../../tools/java/MorrowEntryFurnishingReview.java) verified all seven working approaches and both directions while standing and crouched across the front door and the sitting, kitchen and workroom links. It checked peer revision selection and the saved-source fallback.

| Room | Earlier scene | Fitted scene |
| --- | --- | --- |
| Keeper entrance | [Earlier](../captures/morrow-entry-furnishing-pass/keeper-entry-stock.png) | [Bench, rack and trunk](../captures/morrow-entry-furnishing-pass/keeper-entry-fitted.png) |
| Sitting room | [Earlier](../captures/morrow-entry-furnishing-pass/keeper-sitting-stock.png) | [Seating and table](../captures/morrow-entry-furnishing-pass/keeper-sitting-fitted.png) |
