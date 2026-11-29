# packaging

Turns the Maven build into downloads that run without Java installed. Each one carries its
own small Java runtime, made with `jlink` from only the modules `jdeps` finds
(`java.base`, `java.desktop`, `java.prefs`). The runtime has no debug info, header files or
man pages, and is zip-compressed.

## Build on Windows

```powershell
.\packaging\build-windows.ps1              # tests, then everything below
.\packaging\build-windows.ps1 -SkipTests
.\packaging\build-windows.ps1 -SkipInstaller -SkipServer   # just the portable zip
```

Needs a JDK 21 or newer with `jpackage`: `JAVA_HOME`, or the newest JDK in
`C:\Program Files\Java`. The installer also needs WiX 3. The script uses `candle.exe` from
`PATH`, or downloads the official WiX 3.14 binaries once into `packaging\.tools\` and
checks them against a pinned SHA-256.

Output in `packaging\out\` (not committed):

| File | What it is | Size (1.0.0) |
|---|---|---|
| `Aadukalam-<version>-windows-setup.exe` | Installer: per-user (no admin), Start-menu and desktop shortcuts | 33 MB |
| `Aadukalam-<version>-windows-portable.zip` | Unzip and run `Aadukalam\Aadukalam.exe`, nothing to install | 31 MB |
| `AadukalamServer-<version>-windows.zip` | Optional dedicated server: `AadukalamServer.exe` (window) or `AadukalamServer-Console.exe` (console, `--nogui`) | 33 MB |

The installer's upgrade UUID in the script must never change: it lets a newer installer
replace an older one.

## Files

- `build-windows.ps1`: the build script above.
- `icons/`: the app icon. `IconGen.java` draws it (an original design: four player-colored
  yards, the track and a die) and writes every PNG size plus the multi-size `.ico`:
  `java packaging/icons/IconGen.java packaging/icons`. The same PNGs are in
  `shared/src/main/resources/com/ludorooms/shared/icons/` for the window icons.
- `jpackage/server-console.properties`: the second launcher in the server zip.

Linux (`.deb`) and macOS (`.dmg`) builds run in GitHub Actions (`.github/workflows/release.yml`).
