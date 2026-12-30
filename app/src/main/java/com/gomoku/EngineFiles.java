package com.gomoku;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/** The executable and ORT are installed by Android. Only data goes into app storage. */
final class EngineFiles {
    static final String MODEL = "zhizi-b24.onnx";
    static final String MODEL_SHA = "0654cddd8361315d524fd6e706cd0e7014ed4e2c22587d645229464afdcb45e0";
    static final long MODEL_BYTES = 27105701;
    private final File directory;
    private final Context context;
    private static String checkedModel;

    EngineFiles(Context app) {
        context = app.getApplicationContext();
        directory = context.getNoBackupFilesDir();
    }

    Process launch(SearchProfile profile) throws Exception {
        String path = context.getApplicationInfo().nativeLibraryDir;
        if (path == null) throw new IOException("设备无法加载 ARM64 引擎");
        File libraries = new File(path);
        File engine = new File(libraries, "libkatago.so");
        if (!engine.canExecute() || !new File(libraries, "libonnxruntime.so").isFile()) {
            throw new IOException("缺少 ARM64 引擎文件，请检查安装包");
        }
        prepare();
        ProcessBuilder command = new ProcessBuilder(engine.getAbsolutePath(), "gtp",
                "-model", new File(directory, MODEL).getAbsolutePath(),
                "-config", new File(directory, "engine.cfg").getAbsolutePath(),
                "-override-config", profile.overrideConfig());
        command.directory(directory);
        Map<String, String> env = command.environment();
        env.put("LD_LIBRARY_PATH", libraries.getAbsolutePath());
        env.put("B24_SPIN",profile.spin ? "1" : "0");
        env.put("B24_POOL",profile.placement());
        env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
        return command.start();
    }

    private void prepare() throws Exception {
        synchronized (EngineFiles.class) {
            File model = new File(directory, MODEL);
            String stamp = model.getPath() + "/" + model.lastModified() + "/" + MODEL_SHA;
            if (model.length() != MODEL_BYTES || !stamp.equals(checkedModel)) {
                if (model.length() != MODEL_BYTES || !MODEL_SHA.equals(digest(model))) {
                    copyAsset(MODEL, MODEL_SHA);
                }
                checkedModel = model.getPath() + "/" + model.lastModified() + "/" + MODEL_SHA;
            }
            // Write the small config only when it changed. Never edit a running session's config.
            File config = new File(directory, "engine.cfg");
            try (InputStream raw = context.getAssets().open("engine.cfg")) {
                if (!config.isFile() || !digest(config).equals(transfer(raw, null))) {
                    copyAsset("engine.cfg", null);
                }
            }
        }
    }

    private void copyAsset(String name, String requiredHash) throws Exception {
        AtomicFile target = new AtomicFile(new File(directory, name));
        try (InputStream in = context.getAssets().open(name)) {
            FileOutputStream out = target.startWrite();
            try {
                String hash = transfer(in, out);
                if (requiredHash != null && !requiredHash.equals(hash)) {
                    throw new IOException("智子 b24 权重校验未通过");
                }
                out.getFD().sync();
                target.finishWrite(out);
            } catch (Exception error) {
                target.failWrite(out);
                throw error;
            }
        }
    }

    private static String digest(File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) { return transfer(in, null); }
    }

    static String transfer(InputStream in, OutputStream copy) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) != -1; ) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (copy != null) copy.write(buffer, 0, n);
            hash.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : hash.digest()) {
            hex.append(Character.forDigit((value >>> 4) & 15, 16));
            hex.append(Character.forDigit(value & 15, 16));
        }
        return hex.toString();
    }
}
