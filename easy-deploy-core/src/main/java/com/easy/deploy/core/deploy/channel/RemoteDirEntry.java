package com.easy.deploy.core.deploy.channel;

/**
 * 远程目录条目（用于列目录）
 */
public class RemoteDirEntry {

    private final String name;
    private final boolean dir;
    private final long size;
    private final long mtimeSeconds;
    private final String permissions;

    public RemoteDirEntry(String name, boolean dir, long size, long mtimeSeconds, String permissions) {
        this.name = name;
        this.dir = dir;
        this.size = size;
        this.mtimeSeconds = mtimeSeconds;
        this.permissions = permissions;
    }

    public String getName() {
        return name;
    }

    public boolean isDir() {
        return dir;
    }

    public long getSize() {
        return size;
    }

    public long getMtimeSeconds() {
        return mtimeSeconds;
    }

    public String getPermissions() {
        return permissions;
    }
}
