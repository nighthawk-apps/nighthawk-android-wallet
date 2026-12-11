# E2E device matrix (testnet)

Real phones for cross-client messaging and DRK send/receive between Nighthawk and the
DarkFi team wallet (`darkfi/bin/app`, package `darkfi.darkfi_app`). Nothing here is funded
by default: fund a run from the Mac Studio CLI wallet, and send whatever is left back to it
when the run ends.

## Devices

| Host | Device | Serial | Nighthawk | DarkFi app |
|---|---|---|---|---|
| Mac Studio | Volla Phone Quintus A | `KBVL2408100147` | 3.2.10 (Void debug key) | 0.4.0-alpha |
| Mac Studio | Volla Phone Quintus B | `KBVL2408100253` | 3.2.10 (Void debug key) | 0.4.0-alpha |
| Mac (this) | Pixel 6a | `24271JEGR09244` | `nighthawk-dark` release (upload key) | 0.4.0-alpha |
| Mac Studio | CLI wallet (`drk`) | — | — | funding source |

The Vollas' Nighthawk is signed with Void's debug key, so a build from another machine
cannot update it in place. Build Volla APKs on Void (or reinstall, which wipes the test
wallet). The Pixel takes release builds signed with the testnet upload key.

Funding wallet (Mac Studio `drk`, mined testnet DRK):

```
fUY7xcuinzUCspuuJsv8Xpx7wwxQGLphmJQK8prtrfWfwXnCy59dv9CV
```

## Messaging matrix

Each cell: send in both directions on `#nighthawk` (public) and in a DM, then confirm
delivery, ordering and no duplicates after an app restart. DMs between the clients need
each side's DM key exchanged first (Nighthawk: **+ → Public Key**; DarkFi app: its key share).

| From \ To | Nighthawk Volla A | Nighthawk Volla B | Nighthawk Pixel | DarkFi app Volla A | DarkFi app Volla B | DarkFi app Pixel |
|---|---|---|---|---|---|---|
| Nighthawk Volla A | — | harness ✓ | ☐ | ☐ | ☐ | ☐ |
| Nighthawk Volla B | harness ✓ | — | ☐ | ☐ | ☐ | ☐ |
| Nighthawk Pixel | ☐ | ☐ | — | ☐ | ☐ | ☐ |
| DarkFi app Volla A | ☐ | ☐ | ☐ | — | ☐ | ☐ |
| DarkFi app Volla B | ☐ | ☐ | ☐ | ☐ | — | ☐ |
| DarkFi app Pixel | ☐ | ☐ | ☐ | ☐ | ☐ | — |

"harness ✓": covered by `~/nh-e2e-run/tools/e2e-two-phone-chat-call.sh` on the Studio
(DM pairing plus audio and video call signaling between the two Vollas).

Same-phone pairs (Nighthawk and the DarkFi app on one device) check that the two
DarkIRC stacks coexist; cross-phone pairs check the network path.

## DRK send / receive matrix

Amounts are small (0.1 DRK) so one funding round covers the whole matrix.

| From \ To | Nighthawk Volla A | Nighthawk Volla B | Nighthawk Pixel | DarkFi app (any) | CLI wallet |
|---|---|---|---|---|---|
| CLI wallet (fund) | ☐ | ☐ | ☐ | ☐ | — |
| Nighthawk Volla A | — | ☐ | ☐ | ☐ | ☐ return |
| Nighthawk Volla B | ☐ | — | ☐ | ☐ | ☐ return |
| Nighthawk Pixel | ☐ | ☐ | — | ☐ | ☐ return |
| DarkFi app (any) | ☐ | ☐ | ☐ | — | ☐ return |

For each send check: the sender shows the transaction as pending then confirmed, the
recipient's balance updates after sync, history matches on both sides, and nothing is
duplicated after a rescan. Also send a `drk:` invoice from chat (Nighthawk **Request**)
and pay it from the other client.

## Funding a run (only when a run starts)

From this Mac, through Tailscale SSH to the Studio CLI wallet:

```bash
# One device at a time; --wait polls until a block includes the transaction.
~/GitHub/.e2e-testnet/studio-fund.sh --wait 0.5 <DEVICE_ADDRESS>
```

Copy each device's address from its receive screen ("DarkFi address to receive funds").

## Returning funds (end of every run)

Send each device's remaining balance, minus the fee, back to the CLI wallet address
above, from the app's Send screen. Then on the Studio:

```bash
export PATH="$HOME/bin:$HOME/GitHub/darkfi-bins:$PATH"
drk scan && drk wallet balance
```

Record the run's net cost (fees only) in the run log.
