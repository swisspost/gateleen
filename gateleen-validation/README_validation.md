# gateleen-validation

[ValidationHandler](src/main/java/org/swisspush/gateleen/validation/ValidationHandler.java) checks selected JSON requests and responses against JSON Schema. The [playground configuration](../gateleen-playground/src/main/resources/playground/server/admin/v1/validation) starts with an empty `resources` array.

## Require a book title

Use an isolated [playground](../gateleen-playground/README_playground.md). This exercise temporarily replaces its validation configuration. Save the original first. The schema URI is separate from the URI being checked.

```sh
base=http://localhost:7012/playground
config="$base/server/admin/v1/validation"
curl -fsS "$config" -o validation-before.json
curl -i -X PUT -H 'Content-Type: application/json' "$base/schemas/apis/book" \
  -d '{"$schema":"http://json-schema.org/draft-04/schema#","type":"object","required":["title"],"properties":{"title":{"type":"string"}}}'
```

Save this configuration as `validation.json`. The specific expression matches one resource under `checked`. In an existing application, add this entry to your current list.

```json
{
  "resources": [
    {
      "url": "/playground/learn/checked/[^/]+",
      "method": "PUT",
      "schema": {"location": "/playground/schemas/apis/book", "keepInMemory": 60}
    }
  ]
}
```

```sh
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @validation.json "$config"
curl -i -X PUT -H 'Content-Type: application/json' -d '{}' "$base/learn/checked/1"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma"}' "$base/learn/checked/1"
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @validation-before.json "$config"
```

Expect the empty object to fail with 400 and the titled book to reach storage. The last command restores the original settings. If both writes fail, GET the schema URI and inspect the server log. If both pass, check the first matching rule and the method.

## Match requests and schemas

- [ValidationUtil](src/main/java/org/swisspush/gateleen/validation/ValidationUtil.java) checks entries in order. The first match wins. Java regexes match the **whole** method and URI, including any query. The default method is PUT. Use `GET|PUT` for both.
- PUT checks input, GET checks output and POST checks both. Output checks apply to nonempty 200 responses. A failed output check can occur after the backend has already performed the operation.
- JSON detection uses Accept, Content-Type or an extensionless path. Requests containing `expand`, hook registration paths and requests already marked `X-Valid` skip this handler. Treat the marker as internal.
- [DefaultValidationSchemaProvider](src/main/java/org/swisspush/gateleen/validation/DefaultValidationSchemaProvider.java) fetches `schema.location` with a GET. Optional `keepInMemory` caches a compiled schema by location for 1 to 86400 seconds. Omit it for uncached lookup. Without an explicit location, [Validator](src/main/java/org/swisspush/gateleen/validation/Validator.java) searches the configured schema tree using the path and direction, such as `PUT/in`.
- By default, missing schemas, invalid JSON and schema mismatches fail validation. `setFailOnError(false)` allows validation errors to be logged while continuing.

The configuration itself has a [schema](src/main/resources/gateleen_validation_schema_validation). `ValidationResourceManager.handleValidationResource(request)` rejects a non-conforming PUT with 400. To record changes enable `validationResourceManager.enableResourceLogging(true)` and add a PUT filter for the configuration URI to [logging](../gateleen-logging/README_logging.md).
