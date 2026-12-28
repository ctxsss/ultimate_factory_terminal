package com.ctxsss.ultimate_factory_terminal.client.editor;

import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Native OS open/save file dialog wrapper using Minecraft's bundled LWJGL TinyFileDialogs. */
public final class NativeFileChooser {
    private static final AtomicBoolean OPEN_GUARD = new AtomicBoolean(false);

    private NativeFileChooser() {}

    public static void chooseImportFile(String title, Path defaultDir, Consumer<String> onSelected,
                                        Consumer<String> onError) {
        if (!OPEN_GUARD.compareAndSet(false, true)) return;
        String startPath = defaultDir == null ? "" : defaultDir.toAbsolutePath().toString()
                + java.io.File.separator;
        Minecraft mc = Minecraft.getInstance();
        Thread worker = new Thread(() -> {
            try {
                String result;
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    PointerBuffer filters = stack.mallocPointer(3);
                    filters.put(stack.UTF8("*.sfm"));
                    filters.put(stack.UTF8("*.sfml"));
                    filters.put(stack.UTF8("*.txt"));
                    filters.flip();
                    result = TinyFileDialogs.tinyfd_openFileDialog(
                            title, startPath, filters, "SFML / TXT (*.sfm, *.sfml, *.txt)", false);
                }
                if (result != null && !result.isBlank()) {
                    String selected = result;
                    mc.tell(() -> onSelected.accept(selected));
                }
            } catch (Throwable ex) {
                String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                mc.tell(() -> onError.accept(message));
            } finally {
                OPEN_GUARD.set(false);
            }
        }, "UFT-FileChooser-Import");
        worker.setDaemon(true);
        worker.start();
    }

    public static void chooseExportFile(String title, Path defaultFile, Consumer<String> onSelected,
                                        Consumer<String> onError) {
        if (!OPEN_GUARD.compareAndSet(false, true)) return;
        String startPath = defaultFile == null ? "program.sfm" : defaultFile.toAbsolutePath().toString();
        Minecraft mc = Minecraft.getInstance();
        Thread worker = new Thread(() -> {
            try {
                String result;
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    PointerBuffer filters = stack.mallocPointer(1);
                    filters.put(stack.UTF8("*.sfm"));
                    filters.flip();
                    result = TinyFileDialogs.tinyfd_saveFileDialog(
                            title, startPath, filters, "SFM Program (*.sfm)");
                }
                if (result != null && !result.isBlank()) {
                    String selected = result;
                    mc.tell(() -> onSelected.accept(selected));
                }
            } catch (Throwable ex) {
                String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                mc.tell(() -> onError.accept(message));
            } finally {
                OPEN_GUARD.set(false);
            }
        }, "UFT-FileChooser-Export");
        worker.setDaemon(true);
        worker.start();
    }
}
