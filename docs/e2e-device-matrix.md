# Real-phone test matrix (testnet)

Messages and payments between Nighthawk and the DarkFi team's app (`darkfi/bin/app`, package `darkfi.darkfi_app`). Nothing here is funded by default: fund a run from the command-line wallet, and send what is left back to it afterwards.

## Devices

| Device | Serial | Nighthawk | DarkFi app |
|---|---|---|---|
| Volla Phone Quintus A | `KBVL2408100147` | 3.3.04 debug, signed on the MacBook | 0.4.0-alpha |
| Volla Phone Quintus B | `KBVL2408100253` | 3.3.04 debug, signed on the MacBook | 0.4.0-alpha |
| Pixel 6a | `24271JEGR09244` | release, upload key | 0.4.0-alpha |
| Command-line wallet (`drk`) | – | – | funding source |

An update only installs over the same signing key. Sign debug builds for the Vollas with the MacBook's debug key, and never uninstall the testnet edition there: that deletes its wallet.

## Messages

For each cell, send in both directions in a channel and in a direct message, then check order, delivery and duplicates after a restart. Both sides exchange DM keys first. Channel tests go to [`#random`](darkirc-testing.md).

| From \ To | Nighthawk A | Nighthawk B | Nighthawk Pixel | DarkFi A | DarkFi B | DarkFi Pixel |
|---|---|---|---|---|---|---|
| Nighthawk A | – | ✓ | ☐ | ✓ | ✓ | ☐ |
| Nighthawk B | ✓ | – | ☐ | ✓ | ✓ | ☐ |
| Nighthawk Pixel | ☐ | ☐ | – | ☐ | ☐ | ☐ |
| DarkFi A | ✓ | ✓ | ☐ | – | ✓ | ☐ |
| DarkFi B | ✓ | ✓ | ☐ | ✓ | – | ☐ |
| DarkFi Pixel | ☐ | ☐ | ☐ | ☐ | ☐ | – |

✓ is a channel message seen on the other phone on 2026-12-11, with Nighthawk 3.2.10 over a direct connection. Direct messages and call set-up between the two Vollas are covered by `ChatCallTwoPhoneE2eInstrumentedTest`.

## Payments

| From \ To | Nighthawk A | Nighthawk B | Nighthawk Pixel | DarkFi app | Command line |
|---|---|---|---|---|---|
| Command line | sent | ☐ | ☐ | ☐ | – |
| Nighthawk A | – | sent | ☐ | ☐ | ☐ |
| Nighthawk B | ☐ | – | ☐ | ☐ | ☐ |
| Nighthawk Pixel | ☐ | ☐ | – | ☐ | ☐ |
| DarkFi app | ☐ | ☐ | ☐ | – | ☐ |

**sent**, 2026-12-22 with 3.3.04: the network accepted the payment into its mempool, but no block has confirmed it, because the testnet stopped at height 99889. Repeat these once it produces blocks again.

For each payment check that the sender shows it as pending and then confirmed, that the recipient's balance changes, that both histories agree, and that a rescan doubles nothing. Also pay a request made in chat.

Use 0.1 DRK per payment. At the end, send every balance minus the fee back to the wallet that funded the run, and run `drk scan` there.
