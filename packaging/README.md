# packaging

Everything needed to turn the Maven build into apps that run without Java installed.

- `build-windows.ps1`: builds the Windows installer and the portable zip (and the standalone server zip) from one command.
- `icons/`: the app icon in the sizes the installers need.
- `jpackage/`: options and resources passed to `jpackage`.

Output goes to `packaging/out/` (not committed).
