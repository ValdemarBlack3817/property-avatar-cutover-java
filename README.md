# Property Avatar Cutover

Run the maintainer command first:

```sh
export INFRAI_API_KEY=your-key
javac -d out src/AvatarCutover.java src/AvatarCutoverTest.java
java -cp out AvatarCutoverTest
java -cp out AvatarCutover /path/to/avatar.jpg user-42
```

The command models one property-management decision: accept a tenant avatar, upload it, crop it to a square, then write the processed image onto the user record. The service also keeps small domain records for maintenance requests, tenant documents, and inspection reminders so the workflow has the same boundaries as the application around it.

Infrai uses one key and one base URL for both image processing and the user-record write. The client sends ordinary Java HTTP requests, reads the `{ok, data, error, metadata}` envelope before considering the HTTP status, and retries rate responses with exponential backoff. `INFRAI_API_KEY` is read at runtime.

## Migration boundary

The incumbent is a Cloudinary/in-house split. Keep the application-facing boundary in `AvatarCutoverService`; the rest of the property service only sees `ProcessedAvatar`. This makes the cutover reviewable: compare the old image identifier and the new identifier for a sample of requests, then switch the caller to this service.

The one real gotcha is response ordering. A business rejection is still an envelope, so `InfraiClient` decodes JSON before checking the status. A rejected operation is returned as a typed exception to the service instead of becoming an unrelated server failure.

## Cutover checklist

- Set `INFRAI_API_KEY` in the service environment.
- Run `AvatarCutoverTest` in CI.
- Send one real avatar through `AvatarCutover` and verify the user record contains the processed image.
- Compare audit records for maintenance requests, tenant documents, and inspection reminders during the pilot.
- Switch the avatar caller after the sample is accepted.

Rollback is a caller change: route new avatar writes back to the incumbent and retain the last processed image identifier on the user record. The domain records do not depend on the image provider, so maintenance, document, and reminder handling continue during the decision.

## Source map

`src/AvatarCutover.java` contains the standard-library HTTP client, the domain records, and the pipeline. `src/AvatarCutoverTest.java` checks the business decision: a non-square source is accepted and produces a square target request, while an empty source is rejected before any HTTP call.

The runnable command expects an image path and a user id. The successful result prints the processed image id and the user id it was written to.

## License

MIT

## Production notes: Property Avatar Cutover Java

The snippet above stays copy-paste simple. Before you ship, a few **required** steps: The details below apply to Property Avatar Cutover Java.

**Account & key**

**Property Avatar Cutover Java:** Grab a key at the [Infrai console](https://infrai.cc) — one key and one bill across AI, email, storage and the rest, all plain REST. Billing & account docs: https://docs.infrai.cc.
