# CreativeOrigins

A client-side Fabric mod for Minecraft 26.3: a private creative superflat you can visit without leaving Origin Realms,
and share with friends who also have the mod.

## Using it with friends

Be on the same server, then:

| You want to | Type |
|---|---|
| Visit a friend | `/creative realm tpa <name>` |
| Bring a friend to you | `/creative realm tpahere <name>` |
| Answer a request | click ACCEPT or DENY |
| Go to your own realm | `/creative realm tp` |
| See all commands | `/creative realm` |

Needs Fabric Loader and Fabric API. Hosting also needs [e4mc](https://modrinth.com/mod/e4mc).

## Updating

When a newer release exists, the mod says so the first time you join a server, and holds back joining and hosting until
you update. Clicking **[UPDATE]** downloads it from this repository's releases and closes the game; press Play again. A release that comes out while you are playing is announced within a few minutes.

To publish one: set `version` in `gradle.properties`, commit and push, then push the tag `v<version>`. GitHub builds the
jar and publishes the release.

## Building

Install Java 25, then run `./gradlew build` (`.\gradlew.bat build` on Windows). The jar is written to `build/libs`.
