package com.abusa.geekvpn;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

final class RootShell {

    private static final String SYSTEM_SU = "/system/bin/su";

    private final String suBinary;

    RootShell() {
        suBinary = new File(SYSTEM_SU).exists() ? SYSTEM_SU : "su";
    }

    String run(String script) {
        try {
            Process process = new ProcessBuilder(suBinary, "-c", "sh -s")
                    .redirectErrorStream(true)
                    .start();
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(script.getBytes(StandardCharsets.UTF_8));
            }
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append('\n');
                }
            }
            process.waitFor();
            return output.toString();
        } catch (Exception error) {
            return "error: " + error.getMessage() + '\n';
        }
    }

    boolean hasRoot() {
        return run("id").contains("uid=0");
    }
}
