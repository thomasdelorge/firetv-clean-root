# Root on Fire OS 8 (karat) with perfspill — CVE-2023-6931

GhostLock only covers Fire OS 7 / kernels 4.4–4.9 and its offsets stop at build
`RS8185.3891N`. On a Fire TV Stick 4K Max 2nd Gen (`karat`) running Fire OS 8
build `RS8185.3898N` (kernel `5.10.43-android12-9-g8b4baa819147`) GhostLock
fails (`exp32 install failed`), so use **perfspill** instead:

- [perfspill](https://github.com/R0rt1z2/CVE-2023-6931) by R0rt1z2 —
  perf_event read_size overflow, ARM64 static binary, profile `karat`.
- Verified in the field on `karat` / `AFTKRT`, Fire OS `RS8185.3898N`
  (incremental `0033018559108`), Android 12: `su -c id` returns `uid=0(root)`,
  `getenforce` returns `Permissive`.

## Procedure (verified)

```bash
adb push build/perfspill /data/local/tmp/perfspill
adb shell chmod 755 /data/local/tmp/perfspill

# perfspill NEVER returns: it stays in the foreground as the root daemon.
adb shell "nohup /data/local/tmp/perfspill > /data/local/tmp/perfspill.log 2>&1 &"
sleep 30

adb shell cat /data/local/tmp/perfspill.log     # expect: [+] krw: uid=0 euid=0
adb shell "/data/local/tmp/su -c id"            # expect: uid=0(root)
adb shell "/data/local/tmp/su -c getenforce"    # expect: Permissive
```

Expected log lines (karat, RS8185.3898N):

```
[*] profile: device=karat build=RS8185.3898N kernel=5.10.43-android12-9-g8b4baa819147
[*] profile: using profile karat
[*] main: profile=karat su_path=/data/local/tmp/su
[+] selinux: selinux permissive
[+] krw: uid=0 euid=0
```

Timing on karat: about 20 s total (prime ~0.8 s, perf group ~17 s, probe ~1.3 s,
redirect ~0.6 s). After a successful stage the daemon also exposes
`nc 127.0.0.1:9999` (pty) and `127.0.0.1:9060` (raw).

## Pitfalls (all seen for real)

1. **`perfspill --help` does not print help.** Unknown arguments are ignored and
   the exploit starts immediately. Never probe options on the live device.
2. **The exploit never exits.** Running it with plain `adb shell` hangs and the
   command dies on timeout *after* the useful output. Start it with `nohup ... &`
   and read `/data/local/tmp/perfspill.log`.
3. **A leftover GhostLock `su` breaks `su -c id`.** If `/data/local/tmp/su` is a
   root-owned regular file from an earlier GhostLock attempt, perfspill cannot
   replace it with its symlink (`[W] main: su symlink failed errno=17`) and
   `su -c id` answers `su: connect daemon: Connection refused`. Work with the
   daemon meanwhile, then repair the link through it:
   ```bash
   adb shell "/data/local/tmp/perfspill -c id"      # root via the daemon
   adb shell "/data/local/tmp/perfspill -c 'rm -f /data/local/tmp/su && ln -s /data/local/tmp/perfspill /data/local/tmp/su'"
   ```
4. **Root is in memory only.** Everything is lost at reboot; the binaries stay in
   `/data/local/tmp/`. Re-run the procedure after each boot.
5. **adb authorization is per key.** Casting / screen mirroring restarts adbd and
   can drop the transport; the TV then asks to accept "Allow USB debugging" again
   unless the same `adbkey` is reused. Keep `ANDROID_USER_HOME` pointed at a
   stable directory and keep the accepted key there.
6. **The TV may vanish from the LAN after the exploit** (adbd dead or Wi-Fi down).
   Probe TCP 5555 before blaming the exploit; wake the device and reconnect.

## What perfspill changes on the side

From its `main.c` (not all of it was observed in the log): sets SELinux
permissive and runs, as root, `pm disable` / `pm clear` on
`com.amazon.device.software.ota`, `com.amazon.device.software.ota.override`,
`com.amazon.sneakpeek` and `com.amazon.client.metrics`. Those stay disabled until
something re-enables them — an OTA block that vanishes on reboot is a separate
problem (see the OTA-blocking ticket).
