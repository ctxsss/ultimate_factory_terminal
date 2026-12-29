import net.minecraftforge.fart.api.Renamer;
import net.minecraftforge.fart.api.Transformer;
import net.minecraftforge.srgutils.IMappingFile;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Apply the mappings shipped by the NeoForge 47 installer to the development
 * classpath, then reverse that same mapping for the production mod. */
public final class MapGame {
    private static File library(Path libs, String group, String name, String version, String suffix) {
        return libs.resolve(group.replace('.', '/')).resolve(name).resolve(version)
                .resolve(name + "-" + version + "-" + suffix).toFile();
    }
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path libs = root.resolve("libraries");
        String mcp = "1.20.1-20230612.114412";
        String neo = "1.20.1-47.1.106";
        var srg = IMappingFile.load(library(libs, "de.oceanlabs.mcp", "mcp_config", mcp, "mappings-merged.txt"));
        var official = IMappingFile.load(library(libs, "net.minecraft", "client", mcp, "mappings.txt"));
        var toNamed = srg.reverse().chain(official.reverse());
        File named = root.resolve("named.jar").toFile();
        var tool = Renamer.builder().threads(Math.min(4, Runtime.getRuntime().availableProcessors()))
                .logger(s -> {});
        if (args.length == 3) {
            tool.input(new File(args[1])).output(new File(args[2])).lib(named)
                    .add(Transformer.renamerFactory(toNamed.reverse())).build().run();
            return;
        }
        // The binary patch JAR overrides changed classes in the vanilla SRG JAR.
        // Keep this cache local. Only the project's own classes ship to players.
        File combined = root.resolve("combined.jar").toFile();
        Set<String> seen = new HashSet<>();
        try (var out = new ZipOutputStream(new FileOutputStream(combined))) {
            for (File jar : List.of(library(libs, "net.neoforged", "forge", neo, "client.jar"),
                    library(libs, "net.minecraft", "client", mcp, "srg.jar"),
                    library(libs, "net.neoforged", "forge", neo, "universal.jar"),
                    root.resolve("sfm.jar").toFile())) {
                try (ZipFile zip = new ZipFile(jar)) {
                    var entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        String name = entry.getName();
                        if (!name.endsWith(".class") || name.startsWith("META-INF/") || !seen.add(name)) continue;
                        out.putNextEntry(new ZipEntry(name));
                        try (InputStream in = zip.getInputStream(entry)) { in.transferTo(out); }
                        out.closeEntry();
                    }
                }
            }
        }
        tool.input(combined).output(named).add(Transformer.renamerFactory(toNamed)).build().run();
    }
}
