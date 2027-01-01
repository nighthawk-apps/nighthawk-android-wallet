# Nym, Tor and direct connections

Settings → Network picks one route for the wallet, chat and fiat prices together:

| Route | What it does |
|---|---|
| **Nym** (default) | The built-in Nym client (`nym-smolmix`) sends packets through a five-hop mixnet with cover traffic. Chat reaches the public DarkIRC seeds through the same tunnel. Nym cannot reach `.onion` addresses |
| **Tor** | Built-in Arti `0.49`, or an external SOCKS proxy you enter. Chat uses the `.onion` seeds. Needed for a `.onion` server |
| **Direct** | No proxy. The server sees your IP address |

Both clients run inside the app, in Blackhawk. No separate Tor or Nym app is needed.

## Why mobile defaults to Nym and Desktop defaults to Tor

Android and iOS default to **Nym**. Desktop defaults to **Tor**. Both apps still let you pick Nym, Tor, or Direct in Settings → Network.

Nym's free mixnet quota is sized for the smaller, bursty traffic of a phone wallet: lightwalletd sync, broadcasts, DarkIRC chat, and fiat quotes. That mixnet path is the mobile default because a phone is often on a network the user does not control, and cover traffic plus a five-hop mix hides more of that pattern than a Tor circuit alone.

Desktop keeps Tor as the default for two reasons. A desktop session stays up longer and moves more wallet, chat, and (when used) mining traffic than a phone, so it would burn through Nym's free quota. Desktop also needs `.onion` DarkIRC seeds and `.onion` servers more often, and Nym cannot reach `.onion` addresses.

The defaults are independent. Switching either app in Settings does not change the other. A `.onion` endpoint still requires Tor on every client.

## Behaviour

- The switch is made in one step: the wallet, chat and price requests move to the new route together, and nothing uses the old one afterwards.
- Settings → Advanced → **Disable Direct Connection** makes Direct impossible until you turn it off again, including as a fallback.
- When chat cannot get through Nym, it keeps trying and shows **Continue without Nym**. Only a tap on it connects chat directly, until chat is stopped or the app closes; the wallet stays on Nym. The connection line in chat shows the route really in use, and Disable Direct Connection removes the button.
- Arti listens on a loopback SOCKS port (`127.0.0.1:9050`, or `9150` if that is taken). The listener needs the per-session credentials the app generates, so other apps on the phone cannot use it.
- With **Use built-in Arti** off, the app uses the SOCKS host and port you enter, and does not start Arti.

## Code

| Piece | Where |
|---|---|
| Route selection | `net/PrivacyNetwork.kt`, `net/SessionTransport.kt`, `net/TransportNative.kt` in `darkfi-android-sdk` |
| Nym start and switching | `nym/AppNymCoordinator.kt` |
| Arti start and external SOCKS | `tor/AppTorCoordinator.kt` |
| Shared native part | `transport_manager.rs`, `tor.rs`, `nym.rs` in Blackhawk ([TRANSPORT.md](https://github.com/nighthawk-apps/blackhawk/blob/main/crates/blackhawk/TRANSPORT.md)) |

Tests: `PrivacyNetworkTest`, `TorOutboundSocksTest`, `AppNymCoordinatorTest`, `DarkfiChatPreferencesEmbeddedTorTest` and `DarkfiChatTorRoutingTest` in `darkfi-android-sdk`, and `NymDarkircCoexistenceInstrumentedTest` on a device.
