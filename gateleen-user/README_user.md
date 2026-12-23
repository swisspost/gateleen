# gateleen-user

A user profile combines stored preferences, selected proxy headers and defaults from role profiles. [UserProfileHandler](src/main/java/org/swisspush/gateleen/user/UserProfileHandler.java) can create or enrich a profile during a GET. A PUT merges submitted fields into the stored profile.

## Save a preference

Run on the [local playground](../gateleen-playground/README_playground.md) with a new example user. Use the same user ID in the URI and the proxy header.

```sh
profile=http://localhost:7012/playground/server/users/v1/learn-user/profile
curl -sS -H 'x-rp-usr: learn-user' -H 'x-rp-lang: F' "$profile"
curl -i -X PUT -H 'Content-Type: application/json' -H 'x-rp-usr: learn-user' \
  -d '{"spn":"books"}' "$profile"
curl -sS -H 'x-rp-usr: learn-user' "$profile"
```

Look for `lang` set to `fr` on the first read and `spn` set to `books` on the last. A new profile uses `x-rp-lang` or the first supported `Accept-Language` value and falls back to `de`. Missing details such as mail, department or personalNumber can appear as `unknown`. An invalid JSON update returns 400. DELETE removes the stored profile, so another GET can recreate it.

## Choose which fields to store

[RunConfig.buildUserProfileConfiguration](../gateleen-runconfig/src/main/java/org/swisspush/gateleen/runconfig/RunConfig.java) defines the playground's URI pattern, role root, allowed names and header mappings. Client names include `tour`, `zip`, `context`, `contextIsDefault`, `passkeyChanged`, `volumeBeep`, `torchMode` and `spn`. Unknown incoming fields are filtered. Setting `removeNotAllowedProfileProperties(true)` also marks disallowed submitted fields for removal during the merge.

Here is a field definition for an application using [UserProfileConfiguration](src/main/java/org/swisspush/gateleen/user/UserProfileConfiguration.java). Register it on the builder and allow the stored field name.

```java
UserProfileConfiguration.ProfileProperty username =
    UserProfileConfiguration.ProfileProperty.with("x-rp-usr", "username")
        .setUpdateStrategy(UserProfileConfiguration.UpdateStrategy.UPDATE_ONLY_IF_PROFILE_VALUE_IS_INVALID)
        .setOptional(false)
        .build();

UserProfileConfiguration config = UserProfileConfiguration.create()
    .userProfileUriPattern("/app/server/users/v1/([^/]+)/profile")
    .roleProfilesRoot("/app/server/roles/v1/")
    .rolePattern(ROLE_PATTERN)
    .addAllowedProfileProperties("username", "lang", "spn")
    .removeNotAllowedProfileProperties(true)
    .addProfileProperty(username)
    .build();
```

Use `UPDATE_ALWAYS` to refresh from a valid header when available. Other options include `validationRegex` and `setValueToUseIfNoOtherValidValue`. See [UserProfileManipulater](src/main/java/org/swisspush/gateleen/user/UserProfileManipulater.java) and [UserProfileTest](../gateleen-test/src/test/java/org/swisspush/gateleen/user/UserProfileTest.java).

## Role defaults and delegated requests

[RoleProfileHandler](src/main/java/org/swisspush/gateleen/user/RoleProfileHandler.java) accepts flat JSON at `/playground/server/roles/v1/{role}/profile`. A nested object produces 400. After role updates propagate, matching role values are merged first and user values take precedence. Avoid conflicting defaults across roles.

The profile builder matches `z-gateleen-` or `z-gateleen_` groups. The playground [authorizer](../gateleen-security/README_security.md) uses a different prefix, `z-playground-`. Align both patterns when integrating them. [RoleProfileTest](../gateleen-test/src/test/java/org/swisspush/gateleen/user/RoleProfileTest.java) demonstrates profile inheritance in the integration fixture. [OnBehalfOfTest](../gateleen-test/src/test/java/org/swisspush/gateleen/user/OnBehalfOfTest.java) covers `x-on-behalf-of`.

To audit changes, enable `enableResourceLogging(true)` on each handler and configure [logging](../gateleen-logging/README_logging.md) for the relevant PUT paths. Profile payloads can contain personal data.
