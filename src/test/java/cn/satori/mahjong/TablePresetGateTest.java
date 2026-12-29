package cn.satori.mahjong;

import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.platform.RuleCatalog;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TablePresetGateTest {
    @Test void onlyVisiblePresetsPassTheServerRoomGate() {
        var visible = Set.of("majsoul", "tenhou", "mleague", "riichi_washizu", "riichi_sanma", "sanma_tenhou", "shanxi");
        assertEquals(visible, RuleCatalog.visiblePresetIds());
        assertEquals(25, RuleCatalog.presetIds().size());
        for (String preset : RuleCatalog.presetIds())
            assertEquals(visible.contains(preset), TableSession.canSelectPreset(preset), preset);
        assertFalse(TableSession.canSelectPreset("unknown"));
        assertFalse(TableSession.canSelectPreset(null));
    }
}
