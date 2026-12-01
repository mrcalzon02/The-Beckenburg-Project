# Companion chat winter advisory

The hosted Windows advisory at `d95b34de` failed `CampaignAllyChatTest` on its first thermometer chat assertion. The original test reproduced that assertion failure with `user.timezone=UTC` on December 1 and passed with `America/Anchorage` on November 30 during the same local test session. Sessions derive the season from the local calendar. [Hosted advisory job](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/46548600477/job/142305772888)

The companion publishes the precise instrument reading and adds one unconfirmed activity warning for unusual temperatures. The updated assertion verifies the reading, the conditional warning and the empty second drain. It passed Briar House, the farmhouse and the school under both time zones with the exact Windows runtime archive `bb874eb7cb02dd6570ffeb7216d9e82a30b9ce648ec876222b7c74acd455112f`. [Local before and after outputs](reproduction.txt)
