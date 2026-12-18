package com.easy.deploy.core.deploy.channel.sftp;

import com.easy.deploy.core.deploy.channel.RemoteChannelException;
import com.easy.deploy.core.deploy.channel.RemoteDirEntry;
import com.easy.deploy.core.deploy.channel.RemoteFileStat;
import com.easy.deploy.core.deploy.channel.RemoteOperations;
import com.easy.deploy.core.deploy.util.SftpUtils;
import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.ssh.EasySshClient;
import com.easy.deploy.core.ssh.EasySshExecResult;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpException;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

/**
 * SFTP 远程操作通道：适配 JSch SFTP 通道（JSch 通道非线程安全，每个实例独立持有）
 */
public class SftpRemoteOperations implements RemoteOperations {

    private final EasySshClient sshClient;
    private final Session session;
    private final ChannelSftp sftp;

    public SftpRemoteOperations(EasySshClient sshClient, Session session, ChannelSftp sftp) {
        this.sshClient = sshClient;
        this.session = session;
        this.sftp = sftp;
    }

    @Override
    public RemoteFileStat stat(String path) {
        try {
            SftpATTRS attrs = sftp.stat(path);
            return RemoteFileStat.of(attrs.getSize(), attrs.getMTime(), attrs.isDir());
        } catch (SftpException e) {
            // 与原 SftpUtils 语义一致：任何失败按"不存在"处理
            return RemoteFileStat.missing();
        }
    }

    @Override
    public boolean verifyPath(String path, boolean directory) {
        String current = "";
        for (String part : path.substring(1).split("/")) {
            current += "/" + part;
            try {
                SftpATTRS attrs = sftp.lstat(current);
                boolean expectDirectory = directory || !current.equals(path);
                if (attrs.isLink() || !(expectDirectory ? attrs.isDir() : attrs.isReg())) {
                    throw new RemoteChannelException("Unsafe remote path");
                }
            } catch (SftpException e) {
                if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) {
                    return false;
                }
                throw new RemoteChannelException("Unable to verify remote path", e);
            }
        }
        return true;
    }

    @Override
    public void mkdirs(String dirPath) {
        try {
            SftpUtils.mkdirIfNotExists(sftp, dirPath);
        } catch (SftpException e) {
            throw new RemoteChannelException(Messages.get("channel.mkdirFailed", dirPath, e.getMessage()), e);
        }
    }

    @Override
    public void ensureParentDir(String filePath) {
        try {
            SftpUtils.ensureParentDirExists(sftp, filePath);
        } catch (SftpException e) {
            throw new RemoteChannelException(Messages.get("channel.mkdirFailed", filePath, e.getMessage()), e);
        }
    }

    @Override
    public void upload(Path localFile, String remotePath) {
        try (InputStream in = Files.newInputStream(localFile)) {
            sftp.put(in, remotePath);
        } catch (Exception e) {
            throw new RemoteChannelException(Messages.get("channel.uploadFailed", remotePath, e.getMessage()), e);
        }
    }

    @Override
    public InputStream read(String remotePath) {
        try {
            return sftp.get(remotePath);
        } catch (SftpException e) {
            throw new RemoteChannelException(Messages.get("channel.readFailed", remotePath, e.getMessage()), e);
        }
    }

    @Override
    public List<RemoteDirEntry> list(String path) {
        try {
            Vector<?> entries = sftp.ls(path);
            List<RemoteDirEntry> result = new ArrayList<>(entries.size());
            for (Object obj : entries) {
                ChannelSftp.LsEntry entry = (ChannelSftp.LsEntry) obj;
                String name = entry.getFilename();
                if (".".equals(name) || "..".equals(name)) {
                    continue;
                }
                SftpATTRS attrs = entry.getAttrs();
                result.add(new RemoteDirEntry(name, attrs.isDir(), attrs.getSize(),
                        attrs.getMTime(), attrs.getPermissionsString()));
            }
            return result;
        } catch (SftpException e) {
            throw new RemoteChannelException(Messages.get("channel.listFailed", path, e.getMessage()), e);
        }
    }

    @Override
    public EasySshExecResult exec(String command, long timeoutMs) {
        return sshClient.exec(session, command, timeoutMs);
    }

    @Override
    public void close() {
        sshClient.closeQuietly(sftp);
    }
}
