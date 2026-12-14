# agent-registration

This is a companion backend microservice to the agent-registration-frontend

# Shared code

This repository participates in the following shared packages;

* `app/uk/gov/hmrc/agentregistration/shared` - shared code for agent-registration and agent-registration-frontend
* `app/uk/gov/hmrc/common/shared` - shared code for common functionality

## Important

The `agent-registration-risking` repository is the source of truth for the shared code. It is the **developer's
responsibility** to synchronize any changes with `agent-registration-frontend` and `agent-registration` to
prevent integration issues. For more information, see [Syncing shared 
files](https://github.com/hmrc/agent-registration-risking/blob/-/README.md#syncing-shared-files).

### License

This code is open source software licensed under
the [Apache 2.0 License](http://www.apache.org/licenses/LICENSE-2.0.html).