# gateleen-hook-ts

Use this TypeScript client to observe [Gateleen listener hooks](../gateleen-hook/README_hook.md) from a browser. [HookService](src/hook-service.ts) registers listeners and dispatches messages. [EventBusService](src/event-bus-service.ts) manages the socket connection.

## See a live event

Start the [playground](../README.md#run-the-playground) and open [hooktest-ts.html](http://localhost:7012/playground/hooktest-ts.html). Click **Place Single Hook**, wait for registration and click **PUT Single**. Look for the listener message. Click **Remove Last Hook** and repeat the PUT to check cleanup. **Place Collection Fetching Hook** also reads existing children.

The [demo source](../gateleen-playground/src/main/resources/playground/server/pages/hooktest-ts.html) uses the self-contained `js/gateleen-hook-ts.browser.global.js` bundle. Its `GateleenHookTs` global exposes both service classes. No separate EventBus script is needed.

## Build and import locally

The [Maven build](pom.xml) provisions Node and npm. For standalone development with compatible tools installed, run these commands in `gateleen-hook-ts`.

```sh
npm install
npm run build
npm run lint
npm test
```

The build checks formatting and [tsup](tsup.config.ts) emits ESM, CommonJS, declarations and the browser bundle in `dist/`. Output targets ES2022 and uses the browser Fetch API. The Vert.x client and SockJS are bundled, so consumers need no runtime dependency. The package is not published to an npm registry. In a separate consumer project, install the built directory using `npm install /absolute/path/to/gateleen-hook-ts`.

## Listen for book updates

Use the [two example books](../README.md#create-and-read-your-first-collection) and serve your application on the same origin or configure a proxy for the playground paths.

```typescript
import { EventBusService, HookService } from 'gateleen-hook-ts';

type Book = { title: string };
const bus = new EventBusService('/playground/server/event/v1/sock');
const hooks = new HookService(bus);

async function watchBooks() {
  const subscription = await hooks.listen<Book>(
    { path: '/playground/learn/books/', methods: ['PUT'], fetch: 'collection' },
    (book, event) => console.log(event?.uri, book.title)
  );
  return () => subscription.deregister();
}

watchBooks().then(stop => {
  window.addEventListener('pagehide', stop, { once: true });
}).catch(console.error);
```

Each initial book produces a callback. PUT another book to see a live update. The socket defaults to `/server/event/v1/sock`. The explicit playground prefix matters. The first path segment of the resource also determines where the server should deliver events.

## Choose what to receive

| [HookDefinition](src/types.ts) field | Meaning |
| --- | --- |
| `path` | Resource or collection path |
| `methods` | Array of PUT, POST or DELETE. Handle an absent body if subscribing to deletion. |
| `fetch` | `none` for future messages, `single` for the current resource, `collection` for one callback per child via `?expand=1` |
| `filter` | Optional server-side regex for matching changes |

`listen<T>` returns a promise for a `HookDeregisterer`. The callback receives the payload and optional metadata with `uri`, `method`, `channelId` and `headers` as string pairs. Initial data is delivered as PUT events. Live messages arriving during the initial read are buffered and dispatched afterwards. A missing initial resource (404) is treated as absent.

## Manage connections and cleanup

- Share a service across components. `new HookService()` without an argument opens its own socket on the default path, so per-component instances repeat the handshake and delay the first events. In Angular, provide a singleton wrapper using `@Injectable({ providedIn: 'root' })`. In a Web Component, subscribe on connection and deregister on disconnection. If the component is removed while registration is pending, release the handle when it resolves.
- Call `deregister()` to remove one listener. Call `hooks.dispose()` when the service owner shuts down. This clears registrations, the refresh timer and lifecycle subscriptions. It does not close a shared socket.
- `listen` first waits for the socket and rejects if it is not open within 10 seconds. `bus.waitUntilOpen()` uses the same default timeout. `bus.onOpen(fn)` and `bus.onClose(fn)` return unsubscribe functions. `bus.getEventBus()` returns the underlying client.
- If registration rejects, check the socket URL, `hookconfig` and the PUT to `<path>/_hooks/listeners/http/<id>`. An initial fetch failure other than 404 deregisters the hook and rejects the call.
- Each registration lives 60 seconds on the server. Every 20 seconds the service re-registers only the hooks within 15 seconds of expiry and merges concurrent attempts for the same hook. An abandoned client's hook therefore expires within a minute. The socket reconnects automatically and handlers are rebound when it opens again.

## Test changes

Use `npm run test:coverage` for coverage and `npm run test:ui` for Vitest UI. See [service tests](src/hook-service.spec.ts) and [bus tests](src/event-bus-service.spec.ts). Rebuild the WebJar and upload assets before running [HookTsTest](../gateleen-test/README_test.md). The [Cucumber scenarios](../gateleen-test/src/test/resources/features/hook-ts.feature) exercise the actual page with ChromeDriver. If HookJsTest and HookTsTest fail the same way, suspect the environment rather than the client. A dirty Redis or stale playground on 7012 can make `/playground/server/event/v1/sock/info` return 404, so every "we see the message" step times out. Flush the test Redis, restart the playground and upload again.
