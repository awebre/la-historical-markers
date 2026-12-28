# Backend Native AOT measurements

Docker Desktop 4.93.0 on Apple Silicon emulated linux/amd64. Each new container had 0.25 CPU and 512 MiB. These are process cold starts on a warm Docker host. They exclude image pulls, provisioning, ACA ingress and KEDA polling. Emulation and scheduling affect absolute latency.

| Image | Compressed bytes | Uncompressed bytes | Three starts in ms | Median ms |
| --- | ---: | ---: | --- | ---: |
| Web baseline | 226,852,769 | 538,321,408 | 8386.222, 8920.138, 8815.800 | 8815.800 |
| Web ReadyToRun | 145,001,442 | 347,499,520 | 7583.598, 6936.991, 7145.856 | 7145.856 |
| Web Native AOT | 60,681,035 | 141,119,488 | 1619.027, 1528.018, 1543.087 | 1543.087 |
| Workers baseline | 212,591,791 | 508,206,080 | 4079.769, 3912.188, 3224.572 | 3912.188 |
| Workers ReadyToRun | 128,972,200 | 312,985,600 | 3150.641, 3514.290, 2701.208 | 3150.641 |
| Workers Native AOT | 33,805,689 | 79,832,576 | 767.213, 787.644, 782.489 | 782.489 |
| Migrator (.NET runtime) | 65,841,101 | 151,939,072 | One-shot job | — |

## Method

* Baseline used the unchanged Dockerfiles at `d056902c9f661b77dac7168992028892736e18bb`. ReadyToRun used the same files with `-r linux-x64 -p:PublishReadyToRun=true --no-self-contained` added to publish. Native AOT used the new Dockerfiles.
* For each `docker image save` archive, sum the selected manifest's compressed layer lengths. Decompress each layer and sum the tar stream lengths for the second column of sizes. This counts shared layers per image and excludes metadata, provenance and Docker snapshot overhead.
* Start fresh containers sequentially with `--platform linux/amd64 --cpus=.25 --memory=512m`. Subtract Docker's `State.StartedAt` from the timestamp in `docker logs --timestamps` for Kestrel's first listening message or the worker's application-started message. SQL Server and Azurite were already running. Bootstrap email was unset. Baseline and ReadyToRun Web still checked DbUp against an up-to-date database. Native Web leaves that work to the deployment job.

## Runtime checks

* SQL Server 2022 accepted all six scripts, then zero on a second run. The baseline binary also recognized the new journal. All scripts retained their original bytes and manifest names.
* Web served all 13 public OpenAPI operations across the same 12 paths, Swagger UI, health, invite page and both association files. Region, count, detail and text search passed with approved data. Both numeric and named type filters worked, including `["Official"]` which returned 400 in the baseline. Optional query values accepted the literal `null`.
* A non-root multipart PNG upload, marker submission, photo association, duplicate rejection, pending list, edit, approval and deletion passed. Azurite recorded blob removal. Feedback and report creation, filtering and review passed.
* A test WebAuthn credential completed registration and signed login. SQL stored a 64-byte credential ID, 77-byte key, 226-byte attestation and 140-byte client data. JWT identity, active roles, session and passkey listing, refresh rotation and the reauthentication error passed.
* Workers consumed and deleted all four message types from Azurite 3.37.0, created an OTP and updated the invite. No external mail was sent. The test used local invite logging and empty moderation recipients. A separate reflection-disabled test checked the Resend request with a mock HTTP handler.

Both native publishes reported SqlClient 8.0.0 IL2104. A diagnostic worker publish with `TrimmerSingleWarn=false` identified IL2057, IL2072 and IL2075 in SQL CLR user-defined type handling. Geography calculations run in SQL and return scalar fields. No trim or AOT failures occurred during these checks. Azure deployment and device testing were outside this local run.
