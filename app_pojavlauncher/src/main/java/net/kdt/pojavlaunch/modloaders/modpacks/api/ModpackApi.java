package net.kdt.pojavlaunch.modloaders.modpacks.api;


import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.PojavApplication;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModDetail;
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters;
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchResult;
import net.kdt.pojavlaunch.modloaders.modpacks.models.Constants;
import net.kdt.pojavlaunch.utils.DownloadUtils;

import java.io.IOException;
import java.io.File;
import java.security.NoSuchAlgorithmException;


/**
 *
 */
public interface ModpackApi {

    /**
     * @param searchFilters Filters
     * @param previousPageResult The result from the previous page
     * @return the list of mod items from specified offset
     */
    SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult);

    /**
     * @param searchFilters Filters
     * @return A list of mod items
     */
    default SearchResult searchMod(SearchFilters searchFilters) {
        return searchMod(searchFilters, null);
    }

    /**
     * Fetch the mod details
     * @param item The item that was selected
     * @return Detailed data about a mod(pack)
     */
    ModDetail getModDetails(ModItem item);

    /**
     * Download and install the mod(pack)
     * @param context Context
     * @param modDetail The mod detail data
     * @param selectedVersion The selected version
     */
    default void handleInstallation(Context context, ModDetail modDetail, int selectedVersion) {
        // Doing this here since when starting installation, the progress does not start immediately
        // which may lead to two concurrent installations (very bad)
        if (modDetail == null || modDetail.versionUrls == null
                || selectedVersion < 0 || selectedVersion >= modDetail.versionUrls.length) {
            Toast.makeText(context, "Не удалось определить версию мода", Toast.LENGTH_LONG).show();
            return;
        }

        // Swing Animation Plus changes only the client-side swing animation. Its published
        // releases target Fabric and specific Minecraft versions, so never put it into a
        // vanilla/Forge profile or a profile for a different game version.
        // Sodium is a Fabric-only rendering engine. Install only a release matching
        // the selected Minecraft profile; Modrinth search already filters releases
        // by the active Minecraft version.
        if (Constants.SOURCE_MODRINTH == modDetail.apiSource && "AANobbMI".equals(modDetail.id)) {
            String profileVersionId = LauncherProfiles.getCurrentProfile().lastVersionId;
            String normalizedProfile = profileVersionId == null ? "" : profileVersionId.toLowerCase(java.util.Locale.ROOT);
            String selectedGameVersion = modDetail.mcVersionNames != null
                    && selectedVersion < modDetail.mcVersionNames.length
                    ? modDetail.mcVersionNames[selectedVersion] : null;
            if (!normalizedProfile.contains("fabric") || selectedGameVersion == null
                    || !normalizedProfile.contains(selectedGameVersion.toLowerCase(java.util.Locale.ROOT))) {
                Toast.makeText(context,
                        "Sodium требует Fabric и релиз строго для текущей версии Minecraft.",
                        Toast.LENGTH_LONG).show();
                return;
            }
        }

        if (Constants.SOURCE_MODRINTH == modDetail.apiSource && "qb3Ya6uA".equals(modDetail.id)) {
            String profileVersionId = LauncherProfiles.getCurrentProfile().lastVersionId;
            String normalizedProfile = profileVersionId == null ? "" : profileVersionId.toLowerCase(java.util.Locale.ROOT);
            String gameVersion = null;
            String[] supportedVersions = {"1.21.1", "1.21.4", "1.21.8", "1.21.11"};
            for (String supported : supportedVersions) {
                if (normalizedProfile.contains(supported)) {
                    gameVersion = supported;
                    break;
                }
            }
            if (!normalizedProfile.contains("fabric") || gameVersion == null) {
                Toast.makeText(context,
                        "Swing Animation Plus требует профиль Fabric версии 1.21.1, 1.21.4, 1.21.8 или 1.21.11.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            String selectedGameVersion = modDetail.mcVersionNames != null
                    && selectedVersion < modDetail.mcVersionNames.length
                    ? modDetail.mcVersionNames[selectedVersion] : null;
            if (!gameVersion.equals(selectedGameVersion)) {
                Toast.makeText(context,
                        "Версия анимации не совпадает с выбранным Minecraft " + gameVersion
                                + ". Выбери релиз для " + gameVersion + ".",
                        Toast.LENGTH_LONG).show();
                return;
            }
        }

        if (!modDetail.isModpack) {
            PojavApplication.sExecutorService.execute(() -> {
                try {
                    String url = modDetail.versionUrls[selectedVersion];
                    if (url == null || url.isEmpty()) throw new IOException("Download URL is missing");
                    String fileName = Uri.parse(url).getLastPathSegment();
                    String extension = modDetail.isResourcePack ? ".zip" : ".jar";
                    if (fileName == null || !fileName.toLowerCase(java.util.Locale.ROOT).endsWith(extension)
                            || fileName.contains("/") || fileName.contains("\\\\")) {
                        throw new IOException("Selected file is not a valid " + extension + " file");
                    }
                    String targetFolder = modDetail.isResourcePack ? "resourcepacks" : "mods";
                    File targetDirectory = new File(Tools.getGameDirPath(LauncherProfiles.getCurrentProfile()), targetFolder);
                    if (!targetDirectory.isDirectory() && !targetDirectory.mkdirs()) {
                        throw new IOException("Cannot create " + targetFolder + " directory: " + targetDirectory);
                    }
                    File destination = new File(targetDirectory, fileName);
                    String sha1 = modDetail.versionHashes != null && selectedVersion < modDetail.versionHashes.length
                            ? modDetail.versionHashes[selectedVersion] : null;
                    DownloadUtils.ensureSha1(destination, sha1, () -> {
                        DownloadUtils.downloadFileMonitored(url, destination, null, (current, total) -> { });
                        return null;
                    });
                    String successMessage = modDetail.isResourcePack
                            ? "Ресурс-пак установлен: " + fileName
                            : "Мод установлен: " + fileName;
                    Tools.runOnUiThread(() -> Toast.makeText(context, successMessage, Toast.LENGTH_LONG).show());
                } catch (IOException e) {
                    Tools.showErrorRemote(context, R.string.modpack_install_download_failed, e);
                }
            });
            return;
        }
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.global_waiting);
        PojavApplication.sExecutorService.execute(() -> {
            try {
                ModLoader loaderInfo = installMod(modDetail, selectedVersion);
                if (loaderInfo == null) return;
                loaderInfo.getDownloadTask(new NotificationDownloadListener(context, loaderInfo)).run();
            }catch (IOException e) {
                Tools.showErrorRemote(context, R.string.modpack_install_download_failed, e);
            }
        });
    }

    /**
     * Install the mod(pack).
     * May require the download of additional files.
     * May requires launching the installation of a modloader
     * @param modDetail The mod detail data
     * @param selectedVersion The selected version
     */
    ModLoader installMod(ModDetail modDetail, int selectedVersion) throws IOException;

    /**
     * Imports the mod(pack) from a file.
     * May require the download of additional files.
     * May requires launching the installation of a modloader
     * @param modpackFile Zip file to mrpack or cf zip pack
     */
    ModLoader importModpack(File modpackFile) throws IOException, NoSuchAlgorithmException;
}
