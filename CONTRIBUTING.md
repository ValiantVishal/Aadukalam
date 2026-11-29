# Contributing

Thanks for helping with Aadukalam. Bug reports, ideas and pull requests are all welcome.

## Before you start

- For anything bigger than a small fix, open an issue first so we can agree on the idea.
- Read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). It covers how the parts connect, the
  protocol, the threading rules and the game model.

## Build and test

You need JDK 21 or newer. Maven comes with the repo (the wrapper).

```bash
./mvnw clean test       # macOS / Linux
.\mvnw.cmd clean test   # Windows
```

To try a change, run `./mvnw clean package -DskipTests` and start the app twice:
Host a Game in one, Join a Game in the other (see the README).

## Pull requests

- Branch from `main`; one topic per pull request.
- Small commits with short messages in the existing style, for example
  `rules: own tokens can only share safe squares` or `ui: ...`, `docs: ...`, `tests: ...`.
- `./mvnw clean test` passes before you open the pull request (CI runs it too).
- Add or update tests for what you change. Socket tests use `TestServer` and `TestClient`
  and wait for a specific message, never `Thread.sleep`.
- A rule change also updates the rule-audit table in `docs/ARCHITECTURE.md`.
- Don't commit build output (`target/`, `packaging/out/`).

## Code rules that matter

- The server decides everything about the game; the client only draws what it's told.
- Server locks are `ReentrantLock`, never `synchronized` (the tests check this), and are taken
  in the order handler, room, game.
- On the client, every Swing update goes through `UiEventBus.post(...)`.
- Colors, fonts and timings come from `UiTheme`. No emoji in the UI.
- A new protocol command touches 4 places; see "Adding a command" in the architecture doc.
- Players must run the same version: changing the protocol or the discovery packet means
  everyone updates.

## License

By contributing you agree that your contribution is licensed under the
[AGPL-3.0](LICENSE), like the rest of the project.
