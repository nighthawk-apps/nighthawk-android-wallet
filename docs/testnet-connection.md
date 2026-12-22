# Connecting to the testnet

The testnet edition works without any setup: it connects to `https://testnet.lightwalletd.com:443`, run by Nighthawk Apps, over Nym.

```
Nighthawk ──gRPC──► darkfi-lightwalletd ──JSON-RPC──► darkfid ──P2P──► DarkFi testnet
```

## Using your own server

1. Run `darkfid` for the testnet, and [`darkfi-lightwalletd`](https://github.com/nighthawk-apps/darkfi-lightwalletd) next to it. Its [operations guide](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/OPERATIONS.md) covers the setup, and its [testnet reference](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/TESTNET_REFERENCE.md) lists ports and seeds.
2. Reach it from the phone:

   | Where the app runs | Address |
   |---|---|
   | Phone on USB, or an emulator | `adb reverse tcp:9067 tcp:9067`, then `http://127.0.0.1:9067` |
   | Phone on the network | `https://<host>` on port `443`, `9067` or `9068`, with a certificate |

3. Enter it in Settings → Network → Server and save. Choose **Direct**, because Nym and Tor cannot reach a private address.

Plain `http://` works only for loopback. Any other server needs TLS, and the app must know its certificate: build with `-PLIGHTWALLET_TLS_PIN_SHA256=<64 hex digits>`. Compute the value with

```bash
openssl x509 -in server.crt -outform DER | openssl dgst -sha256 -hex
```

or with `scripts/print_tls_pin.sh` in the `darkfi-lightwalletd` repository.

## Getting test DRK

There is no faucet. Mine it with [Nighthawk Desktop](https://github.com/nighthawk-apps/nighthawk-desktop) or `xmrig`, or ask in `#nighthawk`. Testnet DRK has no value.

## When it does not connect

| Sign | Cause |
|---|---|
| Stuck on connecting with Nym | The mixnet can take a minute on the first start. Try Tor to tell a network problem from a server problem |
| "lightwalletd has not reached darkfid recently" | The server is up, but its `darkfid` is not. Nothing to fix on the phone |
| Height does not move | The testnet may have no miner. Compare with the [explorer](https://explorer.testnet.dark.fi) |
| Certificate error | The server changed its certificate. Update the app |

The server's [connectivity triage](https://github.com/nighthawk-apps/darkfi-lightwalletd/blob/main/docs/connectivity-triage.md) goes deeper.
