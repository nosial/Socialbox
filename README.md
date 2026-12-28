# Socialbox

Socialbox is a complete server and client implementation of the Socialbox protocol in Java, a federated messaging
protocol in the spirit of email. Just like how Alice from example.com can email John at foobar.com, every user has an
address such as `alice@example.com`, every domain runs its own server and servers deliver to each other without relying
on a centralized service.

Unlike email, every account is a key pair. Everything a user says to others is signed by the user, and everything
personal is end-to-end encrypted and synced across the user's devices. No server, including the user's own server, can
read the user's private data or act as the user.

The implementation is based on the [Socialbox Specification](https://github.com/nosial/Socialbox-Specification), the
messages are defined by the [Cap'n Proto schemas](https://github.com/nosial/Socialbox-CapnProto) of the protocol.

> [!WARNING]
> Socialbox is in early development and has no stable release yet. A new version may change how the database is laid out
> without providing a way to convert existing data, don't rely on it for anything you can't afford to lose. During this
> time of early specification definition & development no releases will be made, any stable changes will be pushed to the
> `master` branch of this project.


## Features

 - Full implementation of the protocol for both the client-side and server-side (Batteries included!)
 - End-to-end encrypted mail, direct chats, private group chats, private boards and files
 - Public group chats and boards that can be used by users from any server
 - Voice, video and screen sharing calls directly between devices, the server only helps them find each other (Experimental, unstable.)
 - Post-quantum cryptography by default, signatures use ML-DSA-65 and key exchanges use X25519 combined with ML-KEM-768
 - Accounts can be moved to another server while keeping their keys, data and contacts
 - Same functionality over TCP, WebSocket, HTTP/1.1 and HTTP/3, all from a single port
 - Bots, invitations, reports and management tools for administrators
 - Extensible with [plugins](#plugins) (Also experimental)
 - Extremely configurable for different needs, eg; a server that only hosts boards or a private invite-only server


## Table of Contents

<!-- TOC -->
* [Socialbox](#socialbox)
    * [Features](#features)
    * [Table of Contents](#table-of-contents)
    * [Project Structure](#project-structure)
    * [Requirements](#requirements)
    * [Building from source](#building-from-source)
    * [Library Usage](#library-usage)
        * [Registering an account](#registering-an-account)
        * [Sending and reading mail](#sending-and-reading-mail)
        * [Continuing a session](#continuing-a-session)
    * [Server Usage](#server-usage)
        * [Generating the host key](#generating-the-host-key)
        * [Publishing the DNS record](#publishing-the-dns-record)
        * [Deploying with Docker](#deploying-with-docker)
        * [Running the jar](#running-the-jar)
            * [Without root permissions](#without-root-permissions)
            * [Running as a service](#running-as-a-service)
        * [Signing in as the operator](#signing-in-as-the-operator)
        * [Command-Line Interface](#command-line-interface)
        * [Backups](#backups)
    * [Configuration](#configuration)
        * [Function Sets](#function-sets)
        * [Logging](#logging)
    * [Plugins](#plugins)
    * [Testing](#testing)
    * [Documentation](#documentation)
    * [Contributing](#contributing)
* [License](#license)
<!-- TOC -->



## Project Structure

The project is split up into multiple modules, building the project produces two files that can run on their own without
needing any additional files. `socialbox.jar` is intended for library usage and `socialbox-server.jar` is the complete
server.

| Module                  | Description                                                                                          |
|-------------------------|------------------------------------------------------------------------------------------------------|
| `socialbox-common`      | The code shared by the client and server, such as cryptography, encodings and protocol objects       |
| `socialbox-client`      | The client library, built into `socialbox.jar` along with `socialbox-common` and their dependencies  |
| `socialbox-server`      | The server, built into `socialbox-server.jar`                                                        |
| `socialbox-test-plugin` | A plugin used by the test environment, it's never meant to be used on a real server                  |


## Requirements

To run Socialbox

 - **Java 27 or newer**
 - **MariaDB**, only required by the server
 - `djxl` (`libjxl-tools`) and `prlimit` (`util-linux`), only required by the server to accept display pictures. The
   server disables display pictures if they are not available

To build Socialbox

 - **JDK 27 or newer** and **Maven**
 - **Cap'n Proto** with its standard schemas (`apt install capnproto libcapnp-dev` on Debian)

 > If you have Docker installed then none of the build requirements are needed.


## Building from source

The schemas of the protocol are a git submodule, so clone the repository along with its submodules, the only submodule
is [Socialbox-CapnProto](https://github.com/nosial/Socialbox-CapnProto)

```shell
git clone --recurse-submodules https://github.com/nosial/Socialbox.git
cd Socialbox
```

Then you can build both jar files

```shell
make
```

Or with only Docker installed

```shell
make docker-jars
```

The results are `socialbox-client/target/socialbox.jar` and `socialbox-server/target/socialbox-server.jar`. Builds of
every commit are also available as artifacts in [GitHub Actions](https://github.com/nosial/Socialbox/actions).

| Target             | Description                                                                             |
|--------------------|-----------------------------------------------------------------------------------------|
| `make`             | Builds `socialbox.jar` and `socialbox-server.jar`                                       |
| `make docker-jars` | Builds the same files using Docker                                                      |
| `make image`       | Builds the docker image of the server as `socialbox`                                    |
| `make docs`        | Builds the Javadocs into `target/socialbox-docs.zip`                                    |
| `make run-server`  | Builds and runs the server                                                              |
| `make clean`       | Removes everything that was built, see [Testing](#testing) for the rest of the targets  |


## Library Usage

Add `socialbox.jar` to the classpath of your application, it already contains all the dependencies it needs. For Maven
projects you can install the library to your local repository by running `mvn -DskipTests install` and adding the
dependency to your `pom.xml`

```xml
<dependency>
    <groupId>net.nosial</groupId>
    <artifactId>socialbox-client</artifactId>
    <version>0.1.0</version>
</dependency>
```


### Registering an account

An account is an identity file, which holds the private key of the account. Connecting with an identity that doesn't exist
on the server yet registers it. The server may ask for additional steps such as a display name or accepting its terms of
service, these are answered by the challenge handler.

```java
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.nio.file.Path;

IdentityFile identity = IdentityFile.generate(PeerAddress.parse("alice@example.com"));
identity.save(Path.of("alice.sbkey"), "passphrase");

// Show this to the user, it's the only way to recover the account if the identity is lost
RecoveryCode recoveryCode = RecoveryCode.generate();
System.out.println(recoveryCode.format());

SocialboxClient client = SocialboxClient.builder()
        .identity(identity)
        .recoveryKey(recoveryCode.publicKey())
        .challengeHandler(challenge -> switch(challenge.flag())
        {
            case SET_DISPLAY_NAME -> "Alice";
            // Only accept these after the user has read and agreed to them, see client.documents()
            case VER_TERMS_OF_SERVICE, VER_PRIVACY_POLICY, VER_COMMUNITY_GUIDELINES -> "";
            default -> null;
        })
        .connect();
```

The server is found using the DNS record of the domain, and its keys are remembered after the first connection. A server
that suddenly uses different keys is refused.


### Sending and reading mail

```java
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;

import java.util.List;

client.inbox().send(MailDraft.mail(List.of(PeerAddress.parse("john@foobar.com")), "Hello", "Hi John!"));

// Retrieves everything that arrived since the last call
for(MailboxEntry entry : client.inbox().sync())
{
    OpenedMessage message = client.inbox().open(entry);
    if(message.mail() != null)
    {
        System.out.println(message.mail().plainText());
    }
}
```

The rest of the functionality is split up the same way, eg; `client.chats()`, `client.boards()`, `client.files()`,
`client.contacts()` and `client.settings()`. All errors from a server are thrown as a `SocialboxException`, and a
`VerificationException` is thrown if something is not what its author signed.


### Continuing a session

A session can be saved and continued later instead of creating a new one every time

```java
import net.nosial.socialbox.client.objects.SessionFile;

client.exportSession(true).save(Path.of("alice.session"), "passphrase");
client.close();

SocialboxClient restored = SocialboxClient.restore(SessionFile.load(Path.of("alice.session"), "passphrase"), null);
```

Both files hold private keys, whoever has them can act as the user. Always protect them with a passphrase.


## Server Usage

A server needs a domain, a host key, a DNS record and a MariaDB database. It can be deployed
[with Docker](#deploying-with-docker) or by [running the jar](#running-the-jar) directly, both work the same way.


### Generating the host key

With the jar

```shell
java -jar socialbox-server.jar generate-host-key example.com --authkey host.sbkey --password
```

Or with Docker

```shell
docker run --rm -it -u "$(id -u)" -v "$PWD:/out" ghcr.io/nosial/socialbox:master \
    generate-host-key example.com --authkey /out/host.sbkey --password
```

This prints the settings for your configuration and the DNS record to publish, it also creates `host.sbkey` which is used
to [sign in as the operator](#signing-in-as-the-operator). If the server can be reached at a different host than the
domain itself then add `--host <host[:port]>`, and add `--tls` if the server or its reverse proxy
handles TLS.

The private key and `host.sbkey` are the identity of your server, whoever has one of them can act as your server. Keep a
copy of them offline.


### Publishing the DNS record

Add the printed `TXT` record to your domain at `_socialbox.<domain>`, this is how clients and other servers find your
server and verify its keys. Enabling DNSSEC on your domain is recommended, it allows others to verify the record the
first time they connect to your server.


### Deploying with Docker

The project comes with multiple docker files, only the first one is intended for deploying a server

 - [`Dockerfile`](Dockerfile): The production image, published as `ghcr.io/nosial/socialbox`
 - [`Dockerfile.debug`](Dockerfile.debug): The same server with additional logging, a debugger and profiling enabled
 - [`docker-compose.yml`](docker-compose.yml): The test environment, see [Testing](#testing)

The image is tagged with `master` and `dev` for the latest build of the branch, and with the version for each release.
`latest` is the latest stable release.

Create a `socialbox.yml` file with the settings that were printed when generating the host key

```yaml
instance:
  domain: "example.com"
  name: "Example"

cryptography:
  host_private_key: "ml-dsa-65:..."
```

Below is an example of how a `docker-compose.yml` file might look like for deploying the server with its database

```yaml
services:
  socialbox:
    image: ghcr.io/nosial/socialbox:master
    container_name: socialbox
    restart: unless-stopped
    stop_grace_period: 45s # The server finishes running requests before it stops
    depends_on:
      mariadb:
        condition: service_healthy
    ports:
      - "80:80"
      - "443:443"
      - "443:443/udp" # HTTP/3
    volumes:
      - ./socialbox.yml:/etc/socialbox/socialbox.yml:ro
      - socialbox_data:/var/lib/socialbox
    environment:
      - SB_DATABASE_HOST=mariadb
      - SB_DATABASE_PASSWORD=${MARIADB_PASSWORD:?Set a password}

  mariadb:
    image: mariadb:11
    container_name: socialbox_mariadb
    restart: unless-stopped
    volumes:
      - mariadb_data:/var/lib/mysql
    environment:
      - MARIADB_DATABASE=socialbox
      - MARIADB_USER=socialbox
      - MARIADB_PASSWORD=${MARIADB_PASSWORD:?Set a password}
      - MARIADB_RANDOM_ROOT_PASSWORD=1
    healthcheck:
      test: ["CMD", "healthcheck.sh", "--connect", "--innodb_initialized"]
      interval: 10s
      timeout: 5s
      retries: 10

volumes:
  socialbox_data:
  mariadb_data:
```

The server creates its database tables on the first start. `/var/lib/socialbox` is where uploaded files and temporary
data such as delivery queues are stored, so it must be a volume. For larger servers see
[socialbox.cnf](docker/mariadb/socialbox.cnf) for recommended MariaDB settings.

Without a TLS certificate the server only listens on port 80, which is how it should be deployed behind a reverse proxy.
Add the address of the proxy to `transport.trusted_proxies`, otherwise all users share the same rate limits. To let the
server handle TLS on its own, set `transport.tls_certificate` and `transport.tls_private_key`, this is also required for
HTTP/3.

If the reverse proxy handles TLS then set `transport.public_tls` to `true`, so that the DNS record printed by the server
says so.

> [!NOTE]
> A reverse proxy for websites, such as nginx or Cloudflare, only forwards HTTP and WebSocket connections. Clients and other
> servers try TCP first and then switch to WebSocket on their own, make sure the proxy allows WebSocket connections.


### Running the jar

`socialbox-server.jar` contains everything it needs, only [Java and MariaDB](#requirements) must be installed. Create the
database and its user first, for example with `sudo mariadb`

```sql
CREATE DATABASE socialbox CHARACTER SET utf8mb4;
CREATE USER 'socialbox'@'127.0.0.1' IDENTIFIED BY 'password';
GRANT ALL PRIVILEGES ON socialbox.* TO 'socialbox'@'127.0.0.1';
```

Then add the password to the `socialbox.yml` file with the settings that were printed when generating the host key

```yaml
instance:
  domain: "example.com"
  name: "Example"

cryptography:
  host_private_key: "ml-dsa-65:..."

database:
  password: "password"
```

The configuration is read from `/etc/socialbox/socialbox.yml` unless `SB_CONFIG` is set to a different path. The server
creates its database tables on the first start.

```shell
SB_CONFIG=./socialbox.yml java -jar socialbox-server.jar serve
```


#### Without root permissions

By default, the server listens on port 80 (443 with TLS) and stores its data in `/var/lib/socialbox`, which a regular user
usually can't do. To run it as your own user, for example behind a reverse proxy, change the port and the locations

```shell
export SB_CONFIG=./socialbox.yml
export SB_TRANSPORT_PORT=8080
export SB_TRANSPORT_PUBLIC_PORT=80
export SB_STORE_PATH=./data/store
export SB_FILES_STORAGE_PATH=./data/files
export SB_PICTURES_WORK_PATH=./data/pictures

java -jar socialbox-server.jar serve
```

`transport.public_port` is the port that others connect to, it's the one in your DNS record.


### Signing in as the operator

Set `management.host_sign_in` to `true` and open `host.sbkey` with a client, this signs you in as `host@example.com`
which can manage the server and choose which accounts are administrators. Turn it off again once you have an
administrator, since anyone with the host key can manage your server while it's enabled.

Alternatively, `management.administrators` is a list of accounts that are always administrators with all permissions. By
default, administrators are required to have a password and a one-time password configured.

### Command-Line Interface

Every command works the same way with the jar and in a running container

```shell
java -jar socialbox-server.jar <command>
docker exec socialbox java -jar /opt/socialbox/socialbox-server.jar <command>
```

Commands other than `generate-host-key` and `help` read the configuration of the server, so run them with the same
`SB_CONFIG` and other variables as the server itself.

| Command                                       | Description                                                                          |
|-----------------------------------------------|--------------------------------------------------------------------------------------|
| `serve`                                       | Runs the server (default)                                                            |
| `generate-host-key <domain>`                  | Generates the private key, DNS record and optionally the operator's key file         |
| `export-authkey <file>`                       | Saves the operator's key file of a server that is already configured                 |
| `dns-record`                                  | Prints the DNS record to publish                                                     |
| `trust-host-keys <domain> [<fingerprint>...]` | Shows or accepts the new host keys of another domain after its server started over   |
| `initialize`                                  | Creates the database tables, `--reset` **deletes everything** in the database first  |
| `health`                                      | Checks if the server running on this machine is responding                           |
| `help`                                        | Shows all the commands and their options                                             |

### Backups

 - **The host key**: The private key and `host.sbkey`, never keep them in the same place as the other backups
 - **The configuration**: `socialbox.yml`
 - **The database**: Leave out the contents of the `sessions` table. It holds connection keys that are deleted shortly
   after use, clients sign in again on their own
 - **The uploaded files**: `/var/lib/socialbox/files`, copy them after the database

```shell
docker exec socialbox_mariadb sh -c 'mariadb-dump --single-transaction \
    --ignore-table-data=socialbox.sessions -u socialbox -p"$MARIADB_PASSWORD" socialbox' > socialbox.sql
```

Or without Docker

```shell
sudo mariadb-dump --single-transaction --ignore-table-data=socialbox.sessions socialbox > socialbox.sql
```

## Configuration

The server is configured with a YAML file, only `instance.domain` and `cryptography.host_private_key` are required. See
[socialbox.example.yml](docker/socialbox.example.yml) for every setting along with its default value.

Every setting can also be set with an environment variable, the name is `SB_` followed by the setting in uppercase with
underscores, eg; `database.password` becomes `SB_DATABASE_PASSWORD`. Durations are written like `30s`, `10m` or `14d` and
sizes like `256MB`. The server won't start if a setting is unknown or invalid, and tells you about all of them at once.

| Section          | Description                                                                                  |
|----------------------------------------------------------------------|----------------------------------------------------------------------------------------------|
| `instance`       | The domain and public profile of the server, such as its name, description and picture       |
| `cryptography`   | The host key of the server, and the keys used when changing it                               |
| `documents`      | Your own terms of service, privacy policy and community guidelines                           |
| `transport`      | The ports, TLS certificate, transports and connection limits                                 |
| `dns`            | The nameserver used to find other servers                                                    |
| `federation`     | The limits for communicating with other servers                                              |
| `database`       | The MariaDB connection                                                                       |
| `store`          | The storage for temporary data such as queues                                                |
| `cache`          | The in-memory cache                                                                          |
| `maintenance`    | How often expired data is removed                                                            |
| `registration`   | Who can register and what's required from new accounts                                       |
| `accounts`       | Sessions, failed sign-in attempts and accounts that moved away                               |
| `management`     | The administrators and operator of the server                                                |
| `rate_limits`    | The rate limits for users, visitors and other servers                                        |
| `updates`        | How clients receive updates, including push notifications                                    |
| `notifications`  | How notifications are collected and delivered                                                |
| `capabilities`   | The [function sets](#function-sets) the server runs                                          |
| `pictures`       | How display pictures are checked                                                             |
| `sync`, `files`, `inbox`, `spaces`, `boards`, `chats`, `p2p`, `bots` | The limits and options of each feature   |
| `plugins`        | The enabled [plugins](#plugins) and their settings                                           |

For example, a private server where only existing users can invite new users

```yaml
registration:
  enabled: false
  invitations: "everyone"
```

### Function Sets

The protocol is split up into function sets, a server can choose which ones to run with `capabilities.enabled`. By
default, all of them are enabled. The core is always available, it covers accounts, sessions, contacts and federation.

| Function Set | Description                                                                                       |
|--------------|---------------------------------------------------------------------------------------------------|
| `files`      | Encrypted file uploads that can be shared with others or attached to messages                     |
| `inbox`      | Encrypted mail between users from any server                                                      |
| `boards`     | Community, personal and private boards with posts, comments and votes                             |
| `chats`      | Direct chats, public group chats and private group chats                                          |
| `p2p`        | Calls directly between devices, requires a STUN/TURN server such as [coturn](https://github.com/coturn/coturn) to work on most networks |
| `bots`       | Bots created by users, eg; to bridge other networks                                               |
| `proxy`      | Allows users to connect to other servers without revealing their IP address to them               |
| `reports`    | Reporting content and users, how reports are handled is up to a plugin                            |
| `management` | Managing the accounts, content and settings of the server as an administrator                     |

```yaml
capabilities:
  enabled:
    - "inbox"
    - "files"
```

### Logging

Logs are written to `stdout`. `SB_LOG_LEVEL` sets the log level of the server (`INFO` by default) and
`SB_LOG_LIBRARY_LEVEL` sets the log level of its libraries (`WARN` by default), the available levels are `ERROR`, `WARN`,
`INFO`, `DEBUG` and `TRACE`. Note that `INFO` includes the addresses of accounts, eg; when they register.

## Plugins

The server can be extended with plugins, jar files that can change how the methods of the protocol behave, add their own
registration steps such as a captcha or email verification, and handle HTTP requests under `/plugins/<name>/`.

To use a plugin, place its jar file in `/opt/socialbox/plugins` (see `plugins.directory`) and enable it by its name. The
settings of a plugin go under its name, refer to the plugin's documentation

```yaml
plugins:
  enabled:
    - "example_plugin"
  example_plugin:
    some_setting: "value"
```

The server won't start if an enabled plugin can't be loaded. Plugins run with the same access as the server, so only use
plugins you trust.

To create a plugin, add `socialbox-server` as a `provided` dependency and implement `PluginInterface`

```java
package com.example;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.classes.PluginRegistry;
import net.nosial.socialbox.server.interfaces.PluginInterface;

public class ExamplePlugin implements PluginInterface
{
    @Override
    public String getName()
    {
        return "example_plugin";
    }

    @Override
    public void load(PluginRegistry registry)
    {
        // Runs before the method, next.proceed() continues with the method itself
        registry.onMethod(StandardMethod.BOARDS_CREATE, (call, next) ->
        {
            if(call.getContext().getAddress().username().startsWith("guest"))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Guests can't create boards");
            }

            return next.proceed();
        });
    }
}
```

The class is found using Java's `ServiceLoader`, so the jar must also contain the file
`META-INF/services/net.nosial.socialbox.server.interfaces.PluginInterface` with the name of the class, in this example
`com.example.ExamplePlugin`. See [socialbox-test-plugin](socialbox-test-plugin) for a plugin that uses everything
available to plugins.

## Testing

Unit tests don't require anything else to be running. `MODULE` can be `common`, `client` or `server` to only test one
module. The majority of these tests were AI Generated using locally hosted models.

```shell
make test
make test MODULE=client
```

The integration tests run against a test environment of four servers that communicate with each other, `coffee.com`,
`teapot.com`, `milk.com` and `sugar.com`, each configured for a different purpose. And yes i named them this way. Why?
Because I was hungry at that time, it became a permanent choice down the line.

```shell
make docker-up
make integration
make docker-down
```

| Target                 | Description                                                                                |
|------------------------|------------------------------------------------------------------------------------------|
| `make docker-up`       | Builds and starts the test environment                                                     |
| `make integration`     | Runs the integration tests, `MODULE` can be `client` or `server`                           |
| `make docker-logs`     | Follows the logs of the test environment                                                   |
| `make docker-profiles` | Stops the servers and copies their profiles to `target/profiles`, eg; for JDK Mission Control |
| `make docker-down`     | Removes the test environment along with its data                                           |

The keys and passwords of the test environment are public, never use them for a real server (This should be obvious).

## Documentation

 - [Socialbox Specification](https://github.com/nosial/Socialbox-Specification): The specification of the protocol
 - [Socialbox Cap'n Proto Schemas](https://github.com/nosial/Socialbox-CapnProto): The schemas of every method and object
 - [Javadocs](https://nosial.github.io/Socialbox/): The documentation of the code, updated with every push to `master`. It
   can also be built with `make docs`, or downloaded as `socialbox-docs.zip` from the artifacts of every build

## Contributing

We welcome contributions to Socialbox! Just make a pull request, and please include tests for what you change.
For questions & discussions see the public Telegram community at [@NosialDiscussions](https://t.me/NosialDiscussions).

# License

Copyright (c) 2022-2026 Nosial

This project is licensed under the GNU General Public License version 2 or (at your option) any later version - see the
[LICENSE](LICENSE) file for details.
