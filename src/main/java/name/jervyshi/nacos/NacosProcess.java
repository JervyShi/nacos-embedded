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

import static org.slf4j.LoggerFactory.getLogger;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;

/**
 * The type Nacos process.
 * @author JervyShi
 * @version $Id : NacosProcess.java, v 0.1 2019-02-09 18:17 JervyShi Exp $$
 */
public class NacosProcess implements AutoCloseable {

    /** logger */
    private static final Logger logger               = getLogger(NacosProcess.class);

    private static final int    STOP_TIMEOUT_SECONDS = 30;

    private String              host;

    private NacosPorts          nacosPorts;

    private Process             process;

    /**
     * Instantiates a new Nacos process.
     *
     * @param host the host    
     * @param nacosPorts the nacos ports   
     * @param process the process
     */
    NacosProcess(String host, NacosPorts nacosPorts, Process process) {
        this.host = host;
        this.nacosPorts = nacosPorts;
        this.process = process;
    }

    @Override
    public void close() throws Exception {
        logger.info("Stopping nacos server");
        process.destroy();
        try {
            // the server port is closed first, other ports are only released when the process exits
            if (!process.waitFor(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logger.warn("Nacos server does not stop in {} seconds, kill it", STOP_TIMEOUT_SECONDS);
                process.destroyForcibly().waitFor();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            throw e;
        }
        logger.info("Stopped nacos server");
    }

    /**
     * Gets server port.
     *
     * @return the server port
     */
    public int getServerPort() {
        return nacosPorts.getServerPort();
    }

    /**
     * Gets console port. It is the same as the server port before nacos 3.x.
     *
     * @return the console port
     */
    public int getConsolePort() {
        return nacosPorts.getConsolePort();
    }

    /**
     * Gets host.
     *
     * @return the host
     */
    public String getHost() {
        return host;
    }
}
