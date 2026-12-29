package cn.salasasa.local;

import static cn.salasasa.local.Wire.obj;
import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.riichi.Riichi;
import cn.salasasa.platform.SalasasaProtocol;
import cn.satori.mahjong.protocol.WashizuTiles;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Client hand packets and local discard matching must use the same flagged tile identities. */
class WashizuClientHandProtocolTest {
    private static final int FLAG = WashizuTiles.TRANSPARENT_BIT;

    @Test
    void flaggedHandTilesMatchStockDiscardAndLocalIndex() {
        var player = new TablePlayer(new UUID(3, 1), "p1", 1, -1, 25000);
        player.hand.add(11);
        player.hand.add(12 | FLAG);
        player.hand.add(13 | FLAG);
        player.hand.add(14 | FLAG);
        int flagged = 12 | FLAG;

        JsonObject cut = SalasasaProtocol.cut("riichi", "game", flagged, 1, false, 7);
        assertEquals(flagged, cut.get("TileId").getAsInt(), "client must send the exact flagged hand identity");
        cut.addProperty("local_hand_index", 1);
        assertEquals(1, LocalMatch.discardIndex(player, flagged, cut, 1));

        JsonObject wrongIndex = SalasasaProtocol.cut("riichi", "game", flagged, 1, false, 7);
        wrongIndex.addProperty("local_hand_index", 0);
        assertEquals(-1, LocalMatch.discardIndex(player, flagged, wrongIndex, 1),
                "an opaque tile at another index must not satisfy the flagged tile");

        JsonObject noIndex = new JsonObject();
        noIndex.addProperty("cutClass", false);
        assertEquals(1, LocalMatch.discardIndex(player, flagged, noIndex, 1));

        // Opaque and flagged copies of the same face remain distinct identities.
        player.hand.add(12);
        JsonObject opaque = SalasasaProtocol.cut("riichi", "game", 12, 4, false, 7);
        opaque.addProperty("local_hand_index", 4);
        assertEquals(4, LocalMatch.discardIndex(player, 12, opaque, 4));
        assertEquals(1, LocalMatch.discardIndex(player, flagged, noIndex, 1));
    }

    @Test
    void riichiCandidateWaitsKeepFlaggedKeysForClientHighlightSelection() {
        List<Integer> hand = new ArrayList<>(List.of(
                11, 12, 13, 14, 15, 16, 17, 18, 19,
                21, 22, 23, 31, 31 | FLAG));
        JsonObject context = obj("hand", hand, "melds", List.of(), "config", new JsonObject(),
                "riichi", false, "points", 25000, "liveTiles", 70, "seatWind", 0, "roundWind", 0);
        JsonObject candidates = Riichi.candidateWaits(context);
        assertTrue(candidates.has(Integer.toString(31 | FLAG)),
                "flagged tenpai cut candidates must be keyed by their raw tile code");
        assertTrue(candidates.has("31"));
        // This mirrors PlayBoard.canCut's candidates.has("" + tile) check.
        assertTrue(candidates.has("" + (31 | FLAG)));
        assertFalse(candidates.has("" + (32 | FLAG)));
    }
}
