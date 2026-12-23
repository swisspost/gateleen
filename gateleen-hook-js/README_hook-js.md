# gateleen-hook-js

This is the AngularJS client for [listener hooks](../gateleen-hook/README_hook.md). It registers a listener over HTTP and receives updates over the Vert.x event bus. For a client without AngularJS see [gateleen-hook-ts](../gateleen-hook-ts/README.md).

## Try it in a browser

1. [Build and populate the playground](../README.md#run-the-playground), then open [hooktest.html](http://localhost:7012/playground/hooktest.html).
2. Click **Place Single Hook**, wait for registration, then **PUT Single**. A listener message should appear.
3. Click **Remove Last Hook** and repeat the PUT. That callback should stop receiving changes.
4. Try **Place Single Fetching Hook** after a write. The initial fetch should show the existing value before the next write.

The [demo source](../gateleen-playground/src/main/resources/playground/server/pages/hooktest.html) loads SockJS, the Vert.x browser client, AngularJS and [gateleen-hook.js](src/main/webapp/app/js/gateleen-hook.js). Load these scripts before bootstrapping your app.

## Subscribe from a controller

```javascript
angular.module('library', ['gateleen.hook'])
  .controller('Books', ['$scope', 'Hook', function ($scope, Hook) {
    var remove = Hook.listen('/playground/learn/books', function (book, request) {
      $scope.$evalAsync(function () {
        $scope.lastUpdate = { title: book.title, uri: request.uri };
      });
    }, { methods: ['PUT'], fetch: 'collection' });

    $scope.$on('$destroy', function () { remove(); });
  }]);
```

Use the [example books](../README.md#create-and-read-your-first-collection) for initial data. The first path segment determines the context, so `/playground/learn/books` uses `/playground/server/event/v1/sock`. The returned function unregisters the handler and requests deletion of the remote listener.

| Option | Behavior |
| --- | --- |
| `methods` | Defaults to PUT and POST |
| `fetch` | Omit for future changes only. Use `single` to fetch one resource or `collection` to GET `?expand=1` and dispatch each child. |
| `filter` | Server-side regular expression for matching changes |

The callback receives a payload and request metadata. A collection fetch delivers one synthetic PUT per item. The service renews registrations and handles event bus reconnection. Retain and call each removal function when the consumer goes away.

## Development

The [Maven build](pom.xml) installs its own Node and npm versions and runs Grunt and Karma with ChromeHeadless. From the repository root use `mvn -pl gateleen-hook-js install -PpublicRepos` after the initial build. Inspect [unit tests](src/test/javascript/hook/gateleen-hook.test.js) and the [browser scenarios](../gateleen-test/src/test/resources/features/hook-js.feature). Re-upload playground assets after changes and run [HookJsTest](../gateleen-test/README_test.md) with the UI profile.
