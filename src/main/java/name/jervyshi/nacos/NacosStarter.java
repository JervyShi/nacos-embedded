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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import name.jervyshi.nacos.exception.NacosEmbeddedException;
import name.jervyshi.nacos.infra.NacosBinaryDownloader;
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
    private static final Logger logger                        = LoggerFactory.getLogger(NacosStarter.class);

    private static final int    DEFAULT_START_TIMEOUT_SECONDS = 30;

    private static final int    DESTROY_TIMEOUT_SECONDS       = 5;

    private String              nacosVersion;

    private Path                downloadPath;

    private Path                nacosHomePath;

    private AtomicBoolean       started;

    private String              host;

    private NacosPorts          nacosPorts;

    private String              nacosTokenSecretKey;

    private int                 startTimeoutSeconds;

    /**
     * Instantiates a new Nacos starter.
     *
     * @param nacosVersion the nacos version
     * @param downloadPath the download path
     */
    NacosStarter(String nacosVersion, Path downloadPath, String host, NacosPorts nacosPorts, String nacosTokenSecretKey) {
        this(nacosVersion, downloadPath, host, nacosPorts, nacosTokenSecretKey, DEFAULT_START_TIMEOUT_SECONDS);
    }

    NacosStarter(String nacosVersion, Path downloadPath, String host, NacosPorts nacosPorts,
                 String nacosTokenSecretKey,
                 int startTimeoutSeconds) {
        this.nacosVersion = nacosVersion;
        this.downloadPath = downloadPath;
        this.host = host;
        this.nacosPorts = nacosPorts;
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

            new NacosWaiter(host, serverPort, startTimeoutSeconds)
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
        command.add("-Dserver.port=" + serverPort);
        command.add("-jar");
        command.add(getAbsolutePath("target", "nacos-server.jar"));
        command
            .add("--spring.config.location=classpath:/,optional:classpath:/config/,optional:file:./,optional:file:./config/,optional:file:"
                 + getAbsolutePath("conf") + File.separator);
        command.add("--logging.config=" + getAbsolutePath("conf", "nacos-logback.xml"));
        return command;
    }

    private String getJavaExecutable() {
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome == null || javaHome.isEmpty()) {
            javaHome = System.getProperty("java.home");
        }
        return Paths.get(javaHome, "bin", isWindows() ? "java.exe" : "java").toAbsolutePath()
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
