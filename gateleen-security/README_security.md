# gateleen-security

[Authorizer](src/main/java/org/swisspush/gateleen/security/authorization/Authorizer.java) checks roles against access control lists (ACLs). [ContentTypeConstraintHandler](src/main/java/org/swisspush/gateleen/security/content/ContentTypeConstraintHandler.java) independently checks request media types. The [playground](../gateleen-playground/README_playground.md) runs the media type check first.

## Trace an access decision

Use a disposable local playground. The example assumes no other grants. It creates a read-only role for a single path pattern.

```sh
base=http://localhost:7012/playground
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma"}' "$base/learn/books/2"
curl -i -X PUT -H 'Content-Type: application/json' \
  -d '{"read.books":{"methods":["GET"],"path":"/playground/learn/books/[^/]+"}}' \
  "$base/server/security/v1/acls/reader"
curl -i -H 'x-rp-grp: z-playground-reader' "$base/learn/books/2"
curl -i -H 'x-rp-grp: z-playground-reader' "$base/learn/private/2"
```

After the ACL reloads, the book should return 200. The other path should return 403. Inspect the [ACL schema](src/main/resources/gateleen_security_schema_acl) if the PUT returns 400. To review identity data, see `GET /playground/server/security/v1/user`.

1. [RoleExtractor](../gateleen-core/src/main/java/org/swisspush/gateleen/core/util/RoleExtractor.java) uses `x-rp-grp`, falling back to `x-roles`. It splits comma-separated values, trims and lowercases them, then applies the role pattern. The playground maps `z-playground-reader` to `reader`.
2. When role headers are present, [RoleAuthorizer](src/main/java/org/swisspush/gateleen/security/authorization/RoleAuthorizer.java) adds `everyone` and applies role mappings. A permitted method and matching request URI grant access. Include query strings when designing URI patterns.
3. With neither header present, the playground constructor defaults to `grantAccessWithoutRoles=true`. Applications requiring roles should explicitly choose that policy flag and control identity headers at a trusted boundary. The demo's header values are convenient for local tests.

## Share permissions between roles

PUT the following document to `/playground/server/security/v1/rolemapper`. In general, the `Authorizer` reads ACLs from `<securityRoot>acls/<role>` and mappings from `<securityRoot>rolemapper`. `securityRoot` is its constructor argument and needs a trailing slash. The [mapping schema](src/main/resources/gateleen_security_schema_rolemapper) requires `keepOriginalRole`.

```json
{
  "mappings": [
    {
      "pattern": "library-(staff|volunteer)",
      "role": "reader",
      "keepOriginalRole": false,
      "keepResultingRole": true
    }
  ]
}
```

[RoleMapper](src/main/java/org/swisspush/gateleen/security/authorization/RoleMapper.java) matches whole role names. The two `keep` flags govern which names are forwarded in the group header. `continueMapping` allows further mapping rules to run. See [RoleMapperTest](src/test/java/org/swisspush/gateleen/security/authorization/RoleMapperTest.java) for chained cases.

ACL paths can include header placeholders. For example, `/playground/people/<x-rp-usr>/info` substitutes the current header value. An administrator's separate rule could use `/playground/people/[^/]+/info`. Only use identity values supplied by a trusted upstream.

## Diagnose a 415

The handler ignores a missing Content-Type and strips parameters after `;`. The playground always allows `application/json`, `application/x-www-form-urlencoded` and `multipart/form-data`. Applications pass this list as the constructor's fourth argument, a `List<PatternHolder>` that accepts regexes such as `image/.*`. The three-argument constructor allows none. For other types, it looks for a URI constraint and an allowed type matching the value. A missing match gives 415.

Add an entry like this to the existing [contentTypeConstraints](../gateleen-playground/src/main/resources/playground/server/admin/v1/contentTypeConstraints) resource under `/playground/server/admin/v1/` to accept ZIP uploads on one path.

```json
{
  "/playground/archives/.*": {"allowedTypes": ["application/zip"]}
}
```

`allowedTypes` entries are full-match regexes, for example `video/.*`. An optional `description` documents the entry. Check the [constraint schema](src/main/resources/gateleen_security_contenttype_constraint_schema). To audit ACL changes, enable `authorizer.enableResourceLogging(true)` and configure [payload logging](../gateleen-logging/README_logging.md) for PUT on `/playground/server/security/v1/acls/.*`.
