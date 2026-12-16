package dev.matibsc.hexautils.client.control;

import dev.matibsc.hexautils.entity.titan.LimboTitanEntity;
import dev.matibsc.hexautils.network.TitanActionPayload;

abstract class TitanScreen extends PanelScreen {
    final TitanPanelSession session;
    private int refreshTicks;
    TitanScreen(TitanPanelSession session, String title) { super(title); this.session = session; }
    LimboTitanEntity titan() {
        if (client == null || client.world == null) return null;
        var entity = client.world.getEntityById(session.state.entityId());
        return entity instanceof LimboTitanEntity titan && titan.getUuid().equals(session.state.boss()) ? titan : null;
    }
    @Override public void tick() {
        var titan = titan();
        if (client == null || client.player == null || titan == null || !titan.isAlive()
                || titan.squaredDistanceTo(client.player) > 128 * 128) { close(); return; }
        if (++refreshTicks >= 20) { refreshTicks = 0; session.send(TitanActionPayload.REFRESH_STATS); }
    }
    @Override String status() { return session.message; }
}
