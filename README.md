# agent-registration

This is a companion backend microservice to the agent-registration-frontend

# Shared code

This repository contains code in the `uk.gov.hmrc.agentregistration.shared` package which is meant to be shared with
the [`agent-registration-frontend`](https://github.com/hmrc/agent-registration-frontend) and [
`agent-registration-risking`](https://github.com/hmrc/agent-registration-risking) microservices.

The source code for these shared components is located under:

```
app/uk/gov/hmrc/agentregistration/shared
```

## Important

This `agent-registration` repository is the source of truth for the shared code. It is the **developer's
responsibility** to synchronize any changes with `agent-registration-frontend` and `agent-registration-risking` to
prevent integration issues.

The code is meant to be copied from here, and it should override all corresponding files in the frontend. The
recommended synchronization process is as follows:

### Synchronizing files

This will copy shared scala files between projects. _Hint: use intellij local history if you screw up._

```bash
./syncSharedFiles.sh BACKEND_TO_FRONTEND
```

```bash
./syncSharedFiles.sh FRONTEND_TO_BACKEND
```

```bash
./syncSharedFiles.sh BACKEND_TO_RISKING
```

```bash
./syncSharedFiles.sh RISKING_TO_BACKEND
```

### License

This code is open source software licensed under
the [Apache 2.0 License](http://www.apache.org/licenses/LICENSE-2.0.html).