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

/**
 * The type Nacos ports.
 * @author JervyShi
 * @version $Id : NacosPorts.java, v 0.1 2019-02-10 22:36 JervyShi Exp $$
 */
public class NacosPorts {

    /** offsets of the raft port and the two grpc ports, which nacos derives from the server port */
    static final int[] DERIVED_PORT_OFFSETS = { -1000, 1000, 1001 };

    private int        serverPort;

    private int        consolePort;

    /**
     * Instantiates a new Nacos ports.
     *
     * @param serverPort the server port
     * @param consolePort the console port
     */
    NacosPorts(int serverPort, int consolePort) {
        this.serverPort = serverPort;
        this.consolePort = consolePort;
    }

    /**
     * Getter method for property <tt>serverPort</tt>.
     *
     * @return property value of serverPort
     */
    public int getServerPort() {
        return serverPort;
    }

    /**
     * Getter method for property <tt>consolePort</tt>.
     *
     * @return property value of consolePort
     */
    public int getConsolePort() {
        return consolePort;
    }

    /**
     * Whether the console port is the server port or one of the ports derived from it.
     *
     * @return true if the server and the console can not listen at the same time
     */
    boolean isConsolePortConflicted() {
        boolean conflicted = consolePort == serverPort;
        for (int offset : DERIVED_PORT_OFFSETS) {
            conflicted = conflicted || consolePort == serverPort + offset;
        }
        return conflicted;
    }

}
