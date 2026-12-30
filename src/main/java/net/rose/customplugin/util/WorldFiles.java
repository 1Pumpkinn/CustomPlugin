package net.rose.customplugin.util;

import java.io.File;

/** World data locations. */
public final class WorldFiles {

    private WorldFiles() {
    }

    /** World root: 26.1+ world folders sit under {@code <root>/dimensions/}. */
    public static File root(File worldFolder) {
        for (File folder = worldFolder; folder != null; folder = folder.getParentFile()) {
            if (folder.getName().equals("dimensions") && folder.getParentFile() != null) return folder.getParentFile();
        }
        return worldFolder;
    }
}
