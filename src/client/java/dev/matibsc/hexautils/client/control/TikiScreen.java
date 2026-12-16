package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.entity.GuardianTikiEntity;

abstract class TikiScreen extends PanelScreen {
    final TikiPanelSession session;
    TikiScreen(TikiPanelSession session, String title) { super(title); this.session = session; }
    GuardianTikiEntity guardian() {
        if (client == null || client.world == null) return null;
        var entity = client.world.getEntityById(session.state.entityId());
        return entity instanceof GuardianTikiEntity tiki && tiki.getUuid().equals(session.state.boss()) ? tiki : null;
    }
    @Override public void tick() {
        var tiki = guardian();
        if (client == null || client.player == null || tiki == null || !tiki.isAlive()
                || tiki.squaredDistanceTo(client.player) > 128 * 128) close();
    }
    @Override String status() {
        return session.message;
    }
}
