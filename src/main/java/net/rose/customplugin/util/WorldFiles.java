package net.rose.customplugin.util;

import java.io.File;

/** Where the server keeps files that belong to the whole world, such as player data and statistics. */
public final class WorldFiles {

    private WorldFiles() {
    }

    /**
     * The world's root folder. Since 26.1 a world's own folder is {@code <root>/dimensions/<namespace>/<name>}, while
     * player files stay under the root. A folder that isn't inside {@code dimensions} is returned as it is.
     */
    public static File root(File worldFolder) {
        for (File folder = worldFolder; folder != null; folder = folder.getParentFile()) {
            if (folder.getName().equals("dimensions") && folder.getParentFile() != null) return folder.getParentFile();
        }
        return worldFolder;
    }
}
