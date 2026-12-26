# Nacos Embedded

[![Build Status](https://travis-ci.org/JervyShi/nacos-embedded.svg?branch=master)](https://travis-ci.org/JervyShi/nacos-embedded)
[![codecov](https://codecov.io/gh/jervyshi/nacos-embedded/branch/master/graph/badge.svg)](https://codecov.io/gh/jervyshi/nacos-embedded)

Nacos-embedded provides easy way to run Nacos in integration tests. Inspired by [embedded-consul](https://github.com/pszymczyk/embedded-consul).

Compatible with jdk1.8+. 
Working on all operating systems: Mac(Intel & Apple silicon), Linux, Windows.

## How to get it?

```xml
<dependency>
    <groupId>name.jervyshi</groupId>
    <artifactId>nacos-embedded</artifactId>
    <version>0.4.0</version>
    <scope>test</scope>
</dependency>
```

## Usage

### Manual

```java
public class IntegrationTest {

    private NacosProcess nacosProcess;

    @Before
    public void setup() {
        nacosProcess = NacosStarterBuilder.nacosStarter().build().start();
    }

    @After
    public void cleanup() throws Exception {
        nacosProcess.close();
    }

    /* tests with nacos client */
}
```

`start()` throws `NacosEmbeddedException` when the server can not be started. The message contains the last output of the server.

### Options

| Method | Default |
|---|---|
| `withNacosVersion` | `2.2.1` |
| `withServerPort` | random available port |
| `withConsolePort` | random available port, only used by Nacos 3.x |
| `withJavaHome` | `JAVA_HOME`, or the Java of the current process if it is not set |
| `withHost` | `127.0.0.1` |
| `withDownloadPath` | `nacos-embedded-<version>` in the system temp directory |
| `withNacosTokenSecretKey` | random generated key |

`withNacosVersion("latest")` resolves the latest release from GitHub, which is Nacos 3.x at the moment.

The server listens on all network interfaces and does not require credentials, so only use it in a trusted network. `withHost` is the address used to connect to the server, not the address it listens on.

### Nacos 3.x

The Nacos 3.x server requires JDK 17+. Tests running on an older JDK can start it with another Java:

```java
NacosProcess nacosProcess = NacosStarterBuilder.nacosStarter()
    .withNacosVersion("3.3.1")
    .withJavaHome(Paths.get("/path/to/jdk-17"))
    .build().start();
```

- The console has its own port, see `NacosProcess.getConsolePort()`.
- Auth is disabled, so clients do not need credentials.
- Nacos 3.2+ removed the v1 HTTP API, so Nacos client 2.x or later is required.
