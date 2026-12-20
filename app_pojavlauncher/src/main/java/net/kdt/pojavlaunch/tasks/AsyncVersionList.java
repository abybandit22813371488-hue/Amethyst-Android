package net.kdt.pojavlaunch.tasks;

import static net.kdt.pojavlaunch.PojavApplication.sExecutorService;
import static net.kdt.pojavlaunch.utils.DownloadUtils.downloadString;

import android.util.Log;

import androidx.annotation.Nullable;

import com.google.gson.JsonIOException;
import com.google.gson.JsonSyntaxException;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Loads the Minecraft version manifest with a validated cache fallback. */
public class AsyncVersionList {
    private static final String TAG = "AsyncVersionList";
    private static final long CACHE_MAX_AGE = 86400000L;

    public void getVersionList(@Nullable VersionDoneListener listener, boolean secondPass) {
        sExecutorService.execute(() -> {
            File versionFile = new File(Tools.DIR_CACHE, "version_list.json");
            JMinecraftVersionList versionList = null;

            // Prefer a fresh, valid cache. A corrupt cache must never prevent a network refresh.
            if (versionFile.isFile() &&
                    System.currentTimeMillis() <= versionFile.lastModified() + CACHE_MAX_AGE) {
                versionList = readVersionList(versionFile);
            }

            if (versionList == null) {
                try {
                    versionList = downloadVersionList(LauncherPreferences.PREF_VERSION_REPOS, versionFile);
                } catch (Exception e) {
                    Log.e(TAG, "Refreshing Minecraft version manifest failed", e);
                }
            }

            // If the network is unavailable, an older but valid manifest is still useful.
            if (versionList == null && versionFile.isFile()) {
                versionList = readVersionList(versionFile);
            }

            if (listener != null) listener.onVersionDone(versionList);
        });
    }

    private JMinecraftVersionList readVersionList(File file) {
        try {
            if (!file.isFile() || file.length() == 0) return null;
            String json = Tools.read(file.getAbsolutePath());
            return parseAndValidate(json);
        } catch (Exception e) {
            Log.w(TAG, "Cached version manifest is unreadable; it will be refreshed", e);
            return null;
        }
    }

    private JMinecraftVersionList downloadVersionList(String url, File destination) throws IOException {
        Log.i(TAG, "Downloading Minecraft version manifest from " + url);
        String json = downloadString(url);
        JMinecraftVersionList list;
        try {
            list = parseAndValidate(json);
        } catch (RuntimeException e) {
            throw new IOException("Minecraft version manifest returned invalid JSON", e);
        }

        FileUtils.ensureParentDirectory(destination);
        File temporary = new File(destination.getParentFile(), destination.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(json.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        } catch (IOException e) {
            temporary.delete();
            throw e;
        }

        if (destination.exists() && !destination.delete()) {
            temporary.delete();
            throw new IOException("Unable to replace cached Minecraft version manifest");
        }
        if (!temporary.renameTo(destination)) {
            temporary.delete();
            throw new IOException("Unable to save Minecraft version manifest cache");
        }
        return list;
    }

    private JMinecraftVersionList parseAndValidate(String json) {
        JMinecraftVersionList list = Tools.GLOBAL_GSON.fromJson(json, JMinecraftVersionList.class);
        if (list == null || list.versions == null || list.versions.length == 0 ||
                list.latest == null || !list.latest.containsKey("release")) {
            throw new JsonSyntaxException("Minecraft version manifest is missing required fields");
        }
        return list;
    }

    public interface VersionDoneListener {
        void onVersionDone(JMinecraftVersionList versions);
    }
}
