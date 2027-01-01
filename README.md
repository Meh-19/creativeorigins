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
you update. Clicking **[UPDATE]** downloads it from this repository's releases and closes the game; press Play again.

To publish one: set `version` in `gradle.properties`, build, and create a release tagged `v<version>` with
`creativeorigins-<version>.jar` attached.

## Building

Java 25 and Gradle 9: `gradle build`. The jar is written to `build/libs`.
