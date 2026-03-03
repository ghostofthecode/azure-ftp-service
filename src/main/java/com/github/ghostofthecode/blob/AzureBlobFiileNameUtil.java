package com.github.ghostofthecode.blob;

import java.util.ArrayList;
import java.util.List;

public class AzureBlobFiileNameUtil {
    public static final String SEPARATOR = "/";

    /**
     * Same as resolveFileName but ensures that the result ends with separator, so it can be used for directory names
     * @param workingDirectory current working directory, always starts with /, e.g. "/dir1/dir2"
     * @param name name that needs to be resolved, it can be absolute path (e.g. "/dir3/file.txt")
     * or relative path to working directory (e.g. "dir3/file.txt")
     * @return resolved name, always starts with /, e.g. "/dir1/dir2/file.txt"
     */
    public static String resolveDirectoryName(String workingDirectory, String name) {
        var targetName = resolveFileName(workingDirectory, name);
        return targetName.endsWith(SEPARATOR)
            ? targetName
            : targetName + SEPARATOR;
    }

    /**
     * Resolves absolute or relative name agains working directory
     * @param workingDirectory current working directory, always starts with /, e.g. "/dir1/dir2"
     * @param name name that needs to be resolved, it can be absolute path (e.g. "/dir3/file.txt")
     * or relative path to working directory (e.g. "dir3/file.txt")
     * @return resolved name, always starts with /, e.g. "/dir1/dir2/file.txt"
     */
    public static String resolveFileName(String workingDirectory, String name) {
        return renderPathParts(resolvePathParts(name.startsWith(SEPARATOR) ? "" : workingDirectory, name));
    }

    public static String renderPathParts(List<String> parts) {
        return SEPARATOR + String.join(SEPARATOR, parts);
    }

    public static List<String> resolvePathParts(String... components) {
        var targetPath = new ArrayList<String>();

        for (var component : components) {
            for (var pathPart : component.split(SEPARATOR)) {
                if (pathPart.isEmpty() || pathPart.equals(".")) {
                    continue;
                }
                if (pathPart.equals("..")) {
                    if (!targetPath.isEmpty()) {
                        targetPath.remove(targetPath.size() - 1);
                    }
                } else {
                    targetPath.add(pathPart);
                }
            }
        }

        return targetPath;
    }
}
