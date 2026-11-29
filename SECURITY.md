# Security

## Reporting a problem

Please don't open a public issue for a security problem. Report it privately through GitHub:
go to the repository's **Security** tab and click **Report a vulnerability**
([direct link](https://github.com/ValiantVishal/Aadukalam/security/advisories/new)).

Say what you found, how to reproduce it, and which version you tested. We're a small team
working on this in our free time, so give us some time to reply. We'll keep you posted and
credit you in the fix if you'd like.

## Supported versions

Only the latest release gets fixes. Players in a game must all run the same version anyway.

## What to expect from the design

Aadukalam is made for playing with friends on a network you trust. Some things are
deliberate, so they aren't vulnerabilities on their own:

- Chat, game traffic and voice are **not encrypted**, and there are no accounts or passwords.
  Anyone who can reach the host on the network can see the game in the list and join it.
- The host's app runs the server and opens TCP 5000, UDP 5001 and UDP 5002 (or the next free
  ports) while hosting. Don't forward these ports to the internet; use a VPN to play over
  the internet (see the README).
- The downloads aren't code-signed.

Problems we do want to hear about, for example:

- A player taking over another player's voice or game actions.
- Crashing or freezing the host or other players from a client.
- Anything that lets a client read or write files, or run code, on another machine.
- Getting around the server's limits (connections, wrong room codes, chat rate).
