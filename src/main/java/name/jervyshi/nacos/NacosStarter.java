/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package name.jervyshi.nacos;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import name.jervyshi.nacos.exception.NacosEmbeddedException;
import name.jervyshi.nacos.infra.NacosBinaryDownloader;
import name.jervyshi.nacos.infra.NacosClient;
import name.jervyshi.nacos.infra.NacosWaiter;
import name.jervyshi.nacos.infra.OsResolver;
import name.jervyshi.nacos.infra.ProcessOutputReader;
import name.jervyshi.nacos.infra.ZipUtil;

/**
 * The type Nacos starter.
 *
 * @author JervyShi
 * @version $Id : NacosStarter.java, v 0.1 2019-02-08 17:18 JervyShi Exp $$
 */
public class NacosStarter {

    /**
     * logger
     */
    private static final Logger  logger                        = LoggerFactory.getLogger(NacosStarter.class);

    private static final int     DEFAULT_START_TIMEOUT_SECONDS = 30;

    /** nacos 3.x starts slower, and a crashed server is detected without waiting for the timeout */
    private static final int     V3_START_TIMEOUT_SECONDS      = 120;

    private static final int     DESTROY_TIMEOUT_SECONDS       = 5;

    private static final Pattern MAJOR_VERSION                 = Pattern.compile("^(\\d+)\\.");

    private String               nacosVersion;

    private Path                 downloadPath;

    private Path                 nacosHomePath;

    private AtomicBoolean        started;

    private String               host;

    private NacosPorts           nacosPorts;

    private String               nacosTokenSecretKey;

    private Path                 javaHome;

    private int                  startTimeoutSeconds;

    private boolean              v3;

    /**
     * Instantiates a new Nacos starter.
     *
     * @param nacosVersion the nacos version
     * @param downloadPath the download path
     */
    NacosStarter(String nacosVersion, Path downloadPath, String host, NacosPorts nacosPorts,
                 String nacosTokenSecretKey,
                 Path javaHome) {
        this(nacosVersion, downloadPath, host, nacosPorts, nacosTokenSecretKey, javaHome,
            isV3(nacosVersion) ? V3_START_TIMEOUT_SECONDS : DEFAULT_START_TIMEOUT_SECONDS);
    }

    NacosStarter(String nacosVersion, Path downloadPath, String host, NacosPorts nacosPorts,
                 String nacosTokenSecretKey,
                 Path javaHome,
                 int startTimeoutSeconds) {
        this.nacosVersion = nacosVersion;
        this.downloadPath = downloadPath;
        this.host = host;
        this.v3 = isV3(nacosVersion);
        if (v3 && nacosPorts.isConsolePortConflicted()) {
            throw new NacosEmbeddedException(String.format(
                "console port %d conflicts with server port %d, nacos also uses the ports server port "
                    + "- 1000, + 1000 and + 1001", nacosPorts.getConsolePort(),
                nacosPorts.getServerPort()));
        }
        // the console is served on the server port before 3.x
        this.nacosPorts = v3 ? nacosPorts : new NacosPorts(nacosPorts.getServerPort(),
            nacosPorts.getServerPort());
        this.javaHome = javaHome;
        this.nacosTokenSecretKey = nacosTokenSecretKey;
        this.startTimeoutSeconds = startTimeoutSeconds;
        this.started = new AtomicBoolean(false);
    }

    /**
     * Start nacos process.
     *
     * @return the nacos process
     * @throws NacosEmbeddedException if nacos server can not be started, the process is destroyed in this case
     */
    public NacosProcess start() {
        logger.info("Start new nacos process.");
        if (!started.compareAndSet(false, true)) {
            throw new NacosEmbeddedException(
                "This Nacos Starter already started nacos server. Create new Nacos Server Instance");
        }

        Process process = null;
        ProcessOutputReader outputReader = null;
        try {
            int serverPort = nacosPorts.getServerPort();
            nacosHomePath = Paths.get(downloadPath.toAbsolutePath().toString(),
                String.valueOf(serverPort), "nacos");
            if (!isBinaryDownloaded()) {
                downloadAndUnpackBinary();
            }

            logger.info("Starting nacos server on port: {}", serverPort);
            process = new ProcessBuilder(buildCommand(serverPort))
                .directory(nacosHomePath.toFile()).redirectErrorStream(true).start();
            outputReader = new ProcessOutputReader(process.getInputStream());
            outputReader.start();

            NacosClient nacosClient = v3 ? NacosClient.forV3(host, serverPort,
                nacosPorts.getConsolePort()) : new NacosClient(host, serverPort);
            new NacosWaiter(host, serverPort, startTimeoutSeconds, nacosClient)
                .avoidUntilNacosServerStarted(process);
            logger.info("Nacos server started");
            return new NacosProcess(host, nacosPorts, process);
        } catch (IOException | RuntimeException e) {
            destroy(process, outputReader);
            started.set(false);
            throw new NacosEmbeddedException(buildFailureMessage(e, outputReader), e);
        }
    }

    private List<String> buildCommand(int serverPort) {
        List<String> command = new ArrayList<>();
        command.add(getJavaExecutable());
        command.add("-Dnacos.standalone=true");
        command.add("-Dnacos.core.auth.plugin.nacos.token.secret.key=" + nacosTokenSecretKey);
        command.add("-Dnacos.home=" + nacosHomePath.toAbsolutePath().toString());
        if (v3) {
            addV3Options(command, serverPort);
        } else {
            command.add("-Dserver.port=" + serverPort);
        }
        command.add("-jar");
        command.add(getAbsolutePath("target", "nacos-server.jar"));
        command
            .add("--spring.config.location=classpath:/,optional:classpath:/config/,optional:file:./,optional:file:./config/,optional:file:"
                 + getAbsolutePath("conf") + File.separator);
        command.add("--logging.config=" + getAbsolutePath("conf", "nacos-logback.xml"));
        return command;
    }

    private void addV3Options(List<String> command, int serverPort) {
        for (String packageName : new String[] { "java.lang", "java.lang.reflect", "java.util" }) {
            command.add("--add-opens=java.base/" + packageName + "=ALL-UNNAMED");
        }
        // server.port would be applied to both the main server and the console
        command.add("-Dnacos.server.main.port=" + serverPort);
        command.add("-Dnacos.console.port=" + nacosPorts.getConsolePort());
        // the auth and the datasource plugins are not part of the server jar since 3.2
        command.add("-Dloader.path=" + getAbsolutePath("plugins"));
        command.add("-Dnacos.plugin.auth.nacos.token.secret.key=" + nacosTokenSecretKey);
        // enabled by default in some versions, keep the server accessible without credentials as before
        command.add("-Dnacos.core.auth.enabled=false");
        command.add("-Dnacos.core.auth.admin.enabled=false");
        command.add("-Dnacos.core.auth.console.enabled=false");
    }

    private static boolean isV3(String nacosVersion) {
        Matcher matcher = MAJOR_VERSION.matcher(nacosVersion);
        return matcher.find() && Integer.parseInt(matcher.group(1)) >= 3;
    }

    private String getJavaHome() {
        if (javaHome != null) {
            return javaHome.toString();
        }
        String defaultJavaHome = System.getenv("JAVA_HOME");
        if (defaultJavaHome == null || defaultJavaHome.isEmpty()) {
            defaultJavaHome = System.getProperty("java.home");
        }
        return defaultJavaHome;
    }

    private String getJavaExecutable() {
        return Paths.get(getJavaHome(), "bin", isWindows() ? "java.exe" : "java").toAbsolutePath()
            .toString();
    }

    private void destroy(Process process, ProcessOutputReader outputReader) {
        if (process == null) {
            return;
        }
        try {
            // destroy also closes the output stream, so skip it for an exited process to keep unread output
            if (process.isAlive()) {
                process.destroy();
                if (!process.waitFor(DESTROY_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            }
            if (outputReader != null) {
                // make sure the last output is collected
                outputReader.join(TimeUnit.SECONDS.toMillis(1));
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private String buildFailureMessage(Exception cause, ProcessOutputReader outputReader) {
        String message = String.format(
            "fail to start nacos process, nacosVersion: %s, downloadPath: %s, reason: %s",
            nacosVersion, downloadPath, cause.getMessage());
        String output = outputReader == null ? "" : outputReader.getLastLines();
        if (output.isEmpty()) {
            return message;
        }
        // jdk8 rejects the module options, jdk9+ rejects the class files
        if (output.contains("UnsupportedClassVersionError")
            || output.contains("Unrecognized option: --add-opens")) {
            message += String.format(", java in %s is too old for this nacos version, "
                + "nacos 3.x requires jdk 17+, set it by withJavaHome",
                getJavaHome());
        }
        return message + System.lineSeparator() + "Last output of nacos server:"
            + System.lineSeparator() + output;
    }

    private void downloadAndUnpackBinary() throws IOException {
        Path filePath = getDownloadFilePath();
        // reuse when same zip file already downloaded
        if (!Files.exists(filePath)) {
            logger.info("Download nacos archive to {}", filePath);
            NacosBinaryDownloader.getNacosBinaryArchive(nacosVersion, filePath);
        }

        String unzipLocation = Paths.get(downloadPath.toAbsolutePath().toString(),
            String.valueOf(nacosPorts.getServerPort())).toAbsolutePath().toString();
        logger.info("Unzip nacos archive files into: {}", unzipLocation);

        ZipUtil.unzip(filePath.toAbsolutePath().toString(), unzipLocation);
    }

    private boolean isWindows() {
        return OsResolver.resolve().contains("windows");
    }

    private boolean isBinaryDownloaded() {
        return getNacosServerJar().exists();
    }

    private Path getDownloadFilePath() {
        return Paths.get(downloadPath.toAbsolutePath().toString(),
            String.format("nacos-server-%s.zip", nacosVersion));
    }

    private File getNacosServerJar() {
        Path path = Paths.get(nacosHomePath.toAbsolutePath().toString(), "target",
            "nacos-server.jar");
        return path.toFile();
    }

    private String getAbsolutePath(String... item) {
        return Paths.get(nacosHomePath.toAbsolutePath().toString(), item).toString();
    }
}
