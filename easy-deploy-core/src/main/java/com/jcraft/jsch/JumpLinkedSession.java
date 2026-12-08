package com.jcraft.jsch;

/**
 * 经跳板（堡垒机）建立的目标会话：断开时联动关闭跳板会话，防止连接泄漏。
 * 置于 com.jcraft.jsch 包内（Session 构造器为包私有，仅同包可继承）。
 */
public class JumpLinkedSession extends Session {

    private Session jumpSession;

    public JumpLinkedSession(JSch jsch, String username, String host, int port) throws JSchException {
        super(jsch, username, host, port);
    }

    public void setJumpSession(Session jumpSession) {
        this.jumpSession = jumpSession;
    }

    @Override
    public void disconnect() {
        try {
            super.disconnect();
        } finally {
            if (jumpSession != null && jumpSession.isConnected()) {
                try {
                    jumpSession.disconnect();
                } catch (Exception ignored) {
                    // 跳板断开失败不影响目标会话关闭
                }
            }
        }
    }
}
