package com.easy.deploy.core.ssh;

import com.easy.deploy.core.i18n.Messages;
import com.easy.deploy.core.reader.beans.config.HostServerConfig;
import com.jcraft.jsch.JSchAlgoNegoFailException;

import java.util.Arrays;

/** A host signature mismatch happens before host trust or user authentication. */
public final class HostKeyNegotiationException extends EasySshException {
    private final boolean jumpHost;
    private final boolean compatibilityAvailable;

    HostKeyNegotiationException(HostServerConfig host, boolean jumpHost, JSchAlgoNegoFailException cause) {
        this(host, jumpHost, canOfferCompatibility(host, cause.getServerProposal()), cause);
    }

    static boolean canOfferCompatibility(HostServerConfig host, String serverProposal) {
        return !host.isAllowLegacyRsaHostKey() && serverProposal != null
                && Arrays.asList(serverProposal.split(",")).contains("ssh-rsa");
    }

    private HostKeyNegotiationException(HostServerConfig host, boolean jumpHost,
                                        boolean compatibilityAvailable, JSchAlgoNegoFailException cause) {
        super(Messages.get(compatibilityAvailable ? "ssh.hostKey.legacyRsa" : "ssh.hostKey.incompatible",
                Messages.get(jumpHost ? "ssh.hostKey.jump" : "ssh.hostKey.target"), host.getIp(), host.getPort()), cause);
        this.jumpHost = jumpHost;
        this.compatibilityAvailable = compatibilityAvailable;
    }

    public boolean isJumpHost() {
        return jumpHost;
    }

    public boolean isCompatibilityAvailable() {
        return compatibilityAvailable;
    }
}
