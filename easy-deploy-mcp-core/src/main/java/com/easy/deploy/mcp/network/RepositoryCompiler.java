package com.easy.deploy.mcp.network;

import org.springframework.util.FileSystemUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Compile a bounded set of Git blobs. Do not interpret project build scripts, compiler options or plugins. */
final class RepositoryCompiler {
    private RepositoryCompiler() {}

    static void compile(Path root, Map<String, byte[]> sources, Map<String, byte[]> artifacts) throws Exception {
        Path job = Files.createTempDirectory("mcp-javac-");
        try {
            Path empty = Files.createDirectory(job.resolve("empty"));
            Path out = Files.createDirectory(job.resolve("classes"));
            Set<Path> modules = new LinkedHashSet<>();
            modules.add(root);
            List<String> inputs = new ArrayList<>();
            for (var source : sources.entrySet()) {
                String name = source.getKey();
                int split = name.indexOf("/src/main/java/");
                if (split > 0) modules.add(root.resolve(name.substring(0, split)));
                Path input = job.resolve("src").resolve(name);
                Files.createDirectories(input.getParent());
                Files.write(input, source.getValue(), java.nio.file.StandardOpenOption.CREATE_NEW);
                inputs.add(input.toString());
            }
            List<String> dependencies = classpath(modules);
            if (dependencies.isEmpty()) dependencies.add(empty.toString());
            // A separate empty processor path also prevents service-loaded javac plugins on the classpath.
            List<String> command = new ArrayList<>(List.of(javac(), "-J-Xmx256m", "-proc:none",
                    "-processorpath", empty.toString(), "-sourcepath", empty.toString(), "-implicit:none",
                    "-classpath", String.join(File.pathSeparator, dependencies), "-encoding", "UTF-8", "-d", out.toString()));
            command.addAll(inputs);
            ProcessBuilder builder = new ProcessBuilder(command).directory(job.toFile())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            for (String key : List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "JDK_JAVAC_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH")) {
                builder.environment().remove(key);
            }
            WorkflowTasks.checkpoint();
            Process process = builder.start();
            try {
                if (!process.waitFor(60, TimeUnit.SECONDS)) throw new NetworkGateway.InvalidInput("Compilation timed out");
                if (process.exitValue() != 0) {
                    throw new NetworkGateway.InvalidInput("Compilation failed. Check committed sources and local dependencies");
                }
            } finally {
                if (process.isAlive()) process.destroyForcibly().waitFor();
            }
            WorkflowTasks.checkpoint();
            try (var outputs = Files.walk(out)) {
                var classes = outputs.filter(p -> Files.isRegularFile(p, NOFOLLOW_LINKS)).limit(17).sorted().toList();
                if (classes.isEmpty() || classes.size() + artifacts.size() > 16) {
                    throw new NetworkGateway.InvalidInput("Compilation must produce 1–16 deployable files");
                }
                for (Path file : classes) {
                    String name = out.relativize(file).toString().replace(File.separatorChar, '/');
                    if (!name.endsWith(".class") || Files.size(file) > McpFiles.MAX_FILE_BYTES) {
                        throw new SecurityException("Invalid compiler output");
                    }
                    RepositoryTools.add(artifacts, name, Files.readAllBytes(file));
                }
            }
        } finally {
            FileSystemUtils.deleteRecursively(job);
        }
    }

    private static String javac() {
        String binary = File.separatorChar == '\\' ? "javac.exe" : "javac";
        for (String home : new String[]{System.getProperty("java.home"), System.getenv("JAVA_HOME")}) {
            if (home == null || !Path.of(home).isAbsolute()) continue;
            Path javac = Path.of(home, "bin", binary);
            if (Files.isRegularFile(javac) && Files.isExecutable(javac)) return javac.toString();
        }
        throw new NetworkGateway.InvalidInput("Install a JDK and configure JAVA_HOME on the desktop");
    }

    private static List<String> classpath(Set<Path> modules) throws IOException {
        List<String> entries = new ArrayList<>();
        for (Path module : modules) {
            for (String sub : List.of("target/classes", "build/classes/java/main", "lib", "libs", "target/dependency")) {
                Path dir = module.resolve(sub);
                if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) continue;
                if (!dir.equals(dir.toRealPath()) || dir.toString().contains(File.pathSeparator)) {
                    throw new SecurityException("Invalid classpath");
                }
                if (sub.contains("classes")) {
                    try (var paths = Files.walk(dir)) {
                        if (paths.anyMatch(Files::isSymbolicLink)) throw new SecurityException("Invalid classpath");
                    }
                    entries.add(dir.toString());
                    continue;
                }
                try (var jars = Files.list(dir)) {
                    for (Path jar : jars.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) {
                        if (!Files.isRegularFile(jar, NOFOLLOW_LINKS) || jar.toString().contains(File.pathSeparator)) {
                            throw new SecurityException("Invalid dependency");
                        }
                        // The compiler follows manifest Class-Path entries, including paths outside the repository.
                        try (var file = new JarFile(jar.toFile(), false)) {
                            var manifest = file.getManifest();
                            if (manifest != null && manifest.getMainAttributes().containsKey(Attributes.Name.CLASS_PATH)) {
                                throw new NetworkGateway.InvalidInput("Dependency JAR manifest has an external class path");
                            }
                        }
                        entries.add(jar.toString());
                    }
                }
            }
        }
        return entries;
    }
}
