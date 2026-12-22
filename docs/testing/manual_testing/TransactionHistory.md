# Transaction history

## Before you start
- A testnet wallet with a little DRK, and a second wallet to pay. [How to get testnet DRK](../../testnet-connection.md#getting-test-drk).
- The latest testnet build. The testnet must be producing blocks: compare the height with the [explorer](https://explorer.testnet.dark.fi).

## Test
1. Restore a new, empty wallet and open the transaction history from the Wallet tab. It says that there are no transactions yet.
2. Send 0.1 DRK with a memo from the funded wallet to it. The sender lists the payment as pending.
3. Wait for a block. Both wallets list the payment with the same amount, height and memo, and the sender also lists the fee.
4. Tap the payment and open the explorer link. The explorer shows the same transaction.
5. Settings → Advanced → Rescan. After the scan, the list and the balance are the same as before, with nothing doubled.
