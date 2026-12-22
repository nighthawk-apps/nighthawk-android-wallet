# QR scan

Use a real phone. Prepare three QR codes: a `drk:` address of the same network, a `drk:<address>?amount=0.1&memo=test` request, and any web link.

## Permission
1. Open the scanner with the camera permission denied. The app explains why it needs the camera and offers the system settings.
2. Allow it. The preview appears with a frame.

## Codes
1. The address opens the send screen with the recipient filled in.
2. The request also fills in the amount and the memo.
3. The web link shows an "invalid address" message, and the scanner keeps working.
4. Turn the phone and send the app to the background while scanning. The camera light goes off, and the preview comes back afterwards.
