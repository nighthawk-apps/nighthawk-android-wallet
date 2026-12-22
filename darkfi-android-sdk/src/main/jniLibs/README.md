# Native libraries

Nothing needs to be copied here by hand. These scripts build the libraries for `arm64-v8a` and `x86_64` with NDK `30.0.16248370`, and Gradle packages them from `artifacts/mobile-ffi/<abi>/`:

```bash
./scripts/build-darkfi-mobile-ffi-android.sh   # libblackhawk.so: wallet, chat, mesh, Nym, Tor
./scripts/build-blackhawk-rtc-android.sh       # libblackhawk_rtc.so: calls
```

`.so` files are not in Git. Without `libblackhawk.so` for the phone's ABI the app starts with a stub wallet that cannot sync or send; without `libblackhawk_rtc.so` it cannot make calls.
