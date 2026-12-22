# Nym, Tor and direct connections

Settings → Network picks one route for the wallet, chat and fiat prices together:

| Route | What it does |
|---|---|
| **Nym** (default) | The built-in Nym client (`nym-smolmix`) sends packets through a five-hop mixnet with cover traffic. Chat reaches the public DarkIRC seeds through the same tunnel. Nym cannot reach `.onion` addresses |
| **Tor** | Built-in Arti `0.49`, or an external SOCKS proxy you enter. Chat uses the `.onion` seeds. Needed for a `.onion` server |
| **Direct** | No proxy. The server sees your IP address |

Both clients run inside the app, in Blackhawk. No separate Tor or Nym app is needed.

## Behaviour

- The switch is made in one step: the wallet, chat and price requests move to the new route together, and nothing uses the old one afterwards.
- Settings → Advanced → **Disable Direct Connection** makes Direct impossible until you turn it off again, including as a fallback.
- When Nym runs but never reaches the DarkIRC seeds, chat may connect directly for that session. The connection line in chat shows the route really in use, and Disable Direct Connection prevents this.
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
