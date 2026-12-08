package com.easy.deploy.core.deploy.channel;

/**
 * 远程文件属性。exists=false 表示路径不存在（此时其余字段无意义）。
 */
public class RemoteFileStat {

    private final boolean exists;
    private final long size;
    private final long mtimeSeconds;
    private final boolean dir;

    private RemoteFileStat(boolean exists, long size, long mtimeSeconds, boolean dir) {
        this.exists = exists;
        this.size = size;
        this.mtimeSeconds = mtimeSeconds;
        this.dir = dir;
    }

    public static RemoteFileStat missing() {
        return new RemoteFileStat(false, -1, -1, false);
    }

    public static RemoteFileStat of(long size, long mtimeSeconds, boolean dir) {
        return new RemoteFileStat(true, size, mtimeSeconds, dir);
    }

    public boolean exists() {
        return exists;
    }

    public long getSize() {
        return size;
    }

    public long getMtimeSeconds() {
        return mtimeSeconds;
    }

    public boolean isDir() {
        return dir;
    }
}
