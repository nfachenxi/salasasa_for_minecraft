package cn.satori.mahjong.client;

import cn.salasasa.platform.PlatformText;

import static cn.salasasa.platform.PlatformText.tr;

import static cn.satori.mahjong.client.SalasasaClient.*;
import static cn.satori.mahjong.client.SalasasaClient.Page.*;

import cn.salasasa.platform.*;
import cn.satori.mahjong.TablePackets;

import com.google.gson.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

import static com.mojang.blaze3d.platform.InputConstants.KEY_RETURN;
import static com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
import static com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER;
import static com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT;
import static com.mojang.blaze3d.platform.InputConstants.KEY_TAB;

final class SalasasaScreen extends CompatScreen {
    static final WidgetSprites BUTTON_SPRITES = new WidgetSprites(
            ResourceLocation.withDefaultNamespace("widget/button"),
            ResourceLocation.withDefaultNamespace("widget/button_disabled"),
            ResourceLocation.withDefaultNamespace("widget/button_highlighted"));
    private static final List<String> KEYS =
            List.of("beginner", "intermediate", "advanced", "mcrpl", "majsoul", "tenhou", "sichuan", "sichuan_exchange");
    private static final List<String> NAMES =
            List.of("国标初级", "国标中级", "国标高级", "国标 · MCRPL", "立直 · 雀魂规", "立直 · 天凤规", "四川 · 标准", "四川 · 换三张血战");
    final SalasasaClient c;
    private int x, y, w;
    private final RoomRulePicker rulePicker = new RoomRulePicker();
    private final RoomRuleGrid ruleGrid = new RoomRuleGrid();
    final RoomChoiceMenu choices = new RoomChoiceMenu();
    private final WaitingRoomPanel waitingRoom = new WaitingRoomPanel();
    private final SeatLobbyPanel seatLobby = new SeatLobbyPanel();
    private int panelBottom;
    private int panelTop, panelInset, titleY, seatButtonHeight;
    private final List<Button> seatMenuButtons = new ArrayList<>();
    private WashizuBloodHud.Bounds seatMenuBounds;
    private final StickerPicker stickerPicker = new StickerPicker();
    private EditBox roomName;
    private String draftName;
    private String ruleError = "";
    private boolean settingsOpen;
    private int settingsTab;
    private boolean voteOpen;
    private boolean riichiAdvancedOpen;
    private boolean leaveConfirmOpen;
    private long lastEmptyClickAt;

    boolean isRiichiAdvancedOpen() { return riichiAdvancedOpen; }
    void toggleRiichiAdvanced() { riichiAdvancedOpen = !riichiAdvancedOpen; }
    void openLeaveConfirm() {
        c.board.cancelHandDrag(true);
        c.board.clearHover();
        lastEmptyClickAt = 0;
        leaveConfirmOpen = true;
    }

    void closeLeaveConfirm() {
        leaveConfirmOpen = false;
        rebuildWidgets();
    }

    private void prepareLeaveConfirm() {
        int mw = leaveDialogWidth();
        int mh = leaveDialogHeight();
        int mx = (width - mw) / 2;
        int my = (height - mh) / 2;
        int bw = (mw - 28) / 2;
        button(tr("salasasa.leave.yes"), mx + 10, my + mh - 27, bw, () -> {
            leaveConfirmOpen = false;
            leave();
        });
        button(tr("salasasa.leave.no"), mx + 18 + bw, my + mh - 27, mw - 28 - bw, this::closeLeaveConfirm);
    }

    private void renderLeaveConfirm(GuiGraphics g, int mx, int my, float tick) {
        GuiCompat.pushPose(g);
        GuiCompat.translateZ(g, 400);
        g.fill(0, 0, width, height, 0x77000000);
        int mw = leaveDialogWidth();
        int mh = leaveDialogHeight();
        int modalX = (width - mw) / 2;
        int modalY = (height - mh) / 2;
        g.fill(modalX - 1, modalY - 1, modalX + mw + 1, modalY + mh + 1, 0xff5a7a8c);
        g.fill(modalX, modalY, modalX + mw, modalY + mh, 0xff172530);
        g.fill(modalX, modalY, modalX + mw, modalY + 2, 0xffffa63a);
        g.drawCenteredString(font, Component.translatable("salasasa.leave.title"),
                modalX + mw / 2, modalY + 17, 0xfff3eee4);
        super.render(g, mx, my, tick);
        GuiCompat.popPose(g);
    }

    private int leaveDialogWidth() { return Math.min(width - 24, 196); }

    private int leaveDialogHeight() {
        return 72;
    }

    private java.util.Map<String, String> voicePacks = java.util.Map.of();

    void openSettings() {
        settingsOpen = true;
        voteOpen = false;
        voicePacks = VoicePacks.characters();
    }
    void openVotePopup() { voteOpen = true; settingsOpen = false; }

    SalasasaScreen(SalasasaClient state) {
        super(Component.literal("salasasa").withColor(0xffa500)
                .append(Component.literal(" for minecraft").withColor(0xe4ede9)));
        c = state;
    }

    void refresh() {
        boolean focusedRules = waitingRoom.rules() != null && getFocused() == waitingRoom.rules();
        rebuildWidgets();
        if (focusedRules && inRoom()) setFocused(waitingRoom.rules());
    }

    Button button(String text, int left, int top, int width, Runnable action) {
        return addRenderableWidget(
                Button.builder(Component.literal(text), b -> action.run())
                        .bounds(left, top, width, 19)
                        .build());
    }

    <T extends AbstractWidget> T widget(T value) { return addRenderableWidget(value); }

    void removeChoice(Button item) { removeWidget(item); }

    private EditBox field(String hint, String initial) {
        var label = Component.literal(hint);
        var box = new EditBox(font, x, y, w, 19, label);

        box.setMaxLength(128);
        box.setHint(label);
        box.setValue(initial);
        return addRenderableWidget(box);
    }

    @Override
    protected void init() {
        choices.close(this);
        seatMenuButtons.clear();
        seatMenuBounds = null;
        if (roomName != null) draftName = roomName.getValue();
        w = Math.min(width - 24, switch (c.page) {
            case RULES -> 584;
            case SEAT -> flag(c.seat, "created") ? 494 : c.seatLayout.width;
            default -> 390;
        });
        x = (width - w) / 2;
        y = Math.max(23, (height - 180) / 2);
        panelBottom = Math.min(height - 13, y + 181);
        panelInset = 7;
        seatButtonHeight = 19;
        switch (c.page) {
            case SEAT -> seat();
            case RULES -> rules();
            case GAME -> {
                if (leaveConfirmOpen) {
                    prepareLeaveConfirm();
                    break;
                }
                c.board.widgets(this);
                if (c.board.hasBlockingResultOverlay()) {
                    if (c.board.hasRiichiResult()) {
                        String label = yakuAnnouncerLabel();
                        int buttonWidth = font.width(label) + 14;
                        button(label, width - buttonWidth - 6, 6, buttonWidth, this::toggleYakuAnnouncer);
                    }
                    break;
                }
                String menu = c.tools.menuLabel();
                button(menu, 6, 22, font.width(menu) + 14, c.tools::open);
                if (c.board.active) {
                    int right = width - 6;
                    int nextRight = right;
                        // Top-right left-to-right order: 退出 投票 计分板 设置
                        String settingsLabel = tr("salasasa.ui.settings");
                        int setW = font.width(settingsLabel) + 14;
                        nextRight -= setW;
                        var setBtn = button(settingsLabel, nextRight, 6, setW, () -> {
                            if (settingsOpen) settingsOpen = false;
                            else {
                                openSettings();
                                c.board.closeSeatMenu();
                            }
                            rebuildWidgets();
                        });
                        if (settingsOpen) setBtn.setMessage(Component.literal(settingsLabel).withColor(0xffffb65c));
                        nextRight -= 4;
                    String scoreboard = net.minecraft.client.resources.language.I18n.get("salasasa.ui.scoreboard");
                    int scoreWidth = font.width(scoreboard) + 14;
                    nextRight -= scoreWidth;
                    button(scoreboard, nextRight, 6, scoreWidth,
                            () -> c.tools.openGameTab(TableTools.Tab.SCORES));
                    nextRight -= 4;
                    if (c.tools.mayVote()) {
                        String vote = net.minecraft.client.resources.language.I18n.get("salasasa.game.vote");
                        int voteWidth = font.width(vote) + 14;
                        nextRight -= voteWidth;
                        var voteBtn = button(vote, nextRight, 6, voteWidth, () -> {
                            voteOpen = !voteOpen;
                            if (voteOpen) {
                                settingsOpen = false;
                                c.board.closeSeatMenu();
                            }
                            rebuildWidgets();
                        });
                        if (voteOpen || c.tools.isVoteActive()) {
                            voteBtn.setMessage(Component.literal(vote).withColor(0xffffb65c));
                        }
                        nextRight -= 4;
                    }
                    String quitLabel = tr("salasasa.ui.quit");
                    int quitW = font.width(quitLabel) + 14;
                    nextRight -= quitW;
                    button(quitLabel, nextRight, 6, quitW, () -> {
                        openLeaveConfirm();
                        rebuildWidgets();
                    });
                    if (c.tools.mayVote() && !settingsOpen && (voteOpen || c.tools.isVoteActive())) {
                        int vw = 196;
                        int vx = Math.max(6, width - vw - 6);
                        int vy = 28;
                        String vPhase = str(c.tools.vote, "phase", "idle");
                        int halfW = (vw - 20) / 2;
                        if (vPhase.equals("voting") || vPhase.equals("resume_voting")) {
                            button(tr("salasasa.ui.agree_label"), vx + 8, vy + 30, halfW, () -> {
                                c.action(SalasasaProtocol.vote(c.board.id, "agree"));
                                rebuildWidgets();
                            });
                            button(tr("salasasa.ui.reject"), vx + 12 + halfW, vy + 30, vw - 20 - halfW, () -> {
                                c.action(SalasasaProtocol.vote(c.board.id, "refuse"));
                                rebuildWidgets();
                            });
                        } else if (vPhase.equals("paused")) {
                            button(tr("salasasa.ui.vote_to_resume"), vx + 8, vy + 30, vw - 16, () -> {
                                c.action(SalasasaProtocol.vote(c.board.id, "resume"));
                                rebuildWidgets();
                            });
                        } else if (vPhase.equals("idle")) {
                                button(tr("salasasa.ui.end_game"), vx + 8, vy + 20, halfW + 24, () -> {
                                    c.action(SalasasaProtocol.vote(c.board.id, "end"));
                                    voteOpen = false;
                                    rebuildWidgets();
                                });
                                button(tr("salasasa.ui.cancel"), vx + 12 + halfW + 24, vy + 20, vw - 44 - halfW, () -> {
                                    voteOpen = false;
                                    rebuildWidgets();
                                });
                        }
                    }
                    int menuSeat = c.board.seatMenuOpen();
                    if (menuSeat >= 0 && menuSeat < 4) {
                        int rows = c.board.isEmptySeat(menuSeat) ? 3
                                : (menuSeat != c.board.viewer ? 1 : 0) + (canKickBot(menuSeat) ? 1 : 0);
                        seatMenuBounds = placeSeatMenu(c.board.scoreSlot(menuSeat, width, height), width, height,
                                rows, c.board.bloodHudBounds(font, width, height, rightOverlayWidth()));
                        int mw = seatMenuBounds.width();
                        int mx = seatMenuBounds.x();
                        int rowY = seatMenuBounds.y() + 16;
                        if (c.board.isEmptySeat(menuSeat)) {
                            int[] kinds = {0, 2, 3};
                            String[] names = {tr("salasasa.bot.moqie"), tr("salasasa.bot.efficiency"), tr("salasasa.bot.strong")};
                            for (int bi = 0; bi < kinds.length; bi++) {
                                int k = kinds[bi];
                                seatMenuButtons.add(button("+" + names[bi], mx + 5, rowY, mw - 10, () -> {
                                    var req = new JsonObject();
                                    req.addProperty("seat_original_index", c.board.seatOriginalIndex(menuSeat));
                                    req.addProperty("botKind", k);
                                    c.board.closeSeatMenu();
                                    c.local("addLocalMatchBot", req);
                                    rebuildWidgets();
                                }));
                                rowY += 21;
                            }
                        } else {
                            if (menuSeat != c.board.viewer) {
                                boolean muted = c.board.isStickerMuted(menuSeat);
                                seatMenuButtons.add(button(muted ? tr("salasasa.ui.unmute_stickers") : tr("salasasa.ui.mute_stickers"), mx + 5, rowY, mw - 10, () -> {
                                    c.board.toggleMuteSticker(menuSeat);
                                    c.board.closeSeatMenu();
                                    rebuildWidgets();
                                }));
                                rowY += 21;
                            }
                            if (canKickBot(menuSeat)) {
                                var kickBtn = button(tr("salasasa.ui.kick_bot"), mx + 5, rowY, mw - 10, () -> {
                                    var req = new JsonObject();
                                    req.addProperty("seat_original_index", c.board.seatOriginalIndex(menuSeat));
                                    c.board.closeSeatMenu();
                                    c.local("kickLocalBot", req);
                                    rebuildWidgets();
                                });
                                kickBtn.setMessage(Component.translatable("salasasa.ui.kick_bot").withColor(0xffff8a8a));
                                seatMenuButtons.add(kickBtn);
                            }
                        }
                    }
                    if (settingsOpen) {
                        var panel = settingsPanel(width, height, settingsTab);
                        int pw = panel.bounds().width();
                        int px = panel.bounds().x();
                        int py = panel.bounds().y();
                        int rowW = pw - 16;
                        int halfW = (rowW - 4) / 2;
                        int rightW = rowW - halfW - 4;
                        // Unity-style header tab bar switching settings categories
                        var tab0 = settingsButton(panel, tr("salasasa.settings.tab.visual"), px + 8, py + 6, halfW, () -> {
                            settingsTab = 0;
                            rebuildWidgets();
                        });
                        var tab1 = settingsButton(panel, tr("salasasa.settings.tab.gameplay"), px + 8 + halfW + 4, py + 6, rightW, () -> {
                            settingsTab = 1;
                            rebuildWidgets();
                        });
                        if (settingsTab == 0) tab0.setMessage(Component.translatable("salasasa.settings.tab.visual").withColor(0xffffd479));
                        else tab1.setMessage(Component.translatable("salasasa.settings.tab.gameplay").withColor(0xffffd479));

                        int bodyY = panel.bodyY();
                        if (settingsTab == 0) {
                            boolean rackOn = HandViewMode.current().hasRack;
                            // Top 2x2 grid: 4 rack settings (一排两个)
                            settingsButton(panel, tr("salasasa.settings.hand_view", HandViewMode.current().displayName()), px + 8, bodyY, halfW, () -> {
                                HandViewMode.next();
                                rebuildWidgets();
                            });
                            settingsButton(panel, rackOn ? tr("salasasa.settings.rack_off") : tr("salasasa.settings.rack_on"), px + 8 + halfW + 4, bodyY, rightW, () -> {
                                HandViewMode.set(rackOn ? HandViewMode.STANDARD : HandViewMode.RACK_FACING);
                                rebuildWidgets();
                            });
                            var shapeBtn = settingsButton(panel, tr("salasasa.settings.rack_shape", rackOn ? HandViewMode.rackShape().displayName() : tr("salasasa.ui.disabled")), px + 8, bodyY + panel.step(), halfW, () -> {
                                HandViewMode.nextRackShape();
                                rebuildWidgets();
                            });
                            shapeBtn.active = rackOn;
                            var styleBtn = settingsButton(panel, tr("salasasa.settings.rack_style", rackOn ? HandViewMode.rackStyle().displayName() : tr("salasasa.ui.disabled")), px + 8 + halfW + 4, bodyY + panel.step(), rightW, () -> {
                                HandViewMode.nextRackStyle();
                                rebuildWidgets();
                            });
                            styleBtn.active = rackOn;
                            settingsButton(panel, tr("salasasa.settings.aura", PlayPreferences.auraStyle().label()), px + 8, bodyY + 2 * panel.step(), rowW, () -> {
                                PlayPreferences.toggleAuraStyle();
                                rebuildWidgets();
                            });
                            settingsButton(panel, tr("salasasa.settings.animation_speed", PlayPreferences.animationSpeedLabel()),
                                    px + 8, bodyY + 3 * panel.step(), rowW, () -> {
                                        PlayPreferences.cycleAnimationSpeed();
                                        rebuildWidgets();
                                    });
                            settingsButton(panel, tr("salasasa.settings.glass_display", PlayPreferences.glassDisplay().label()),
                                    px + 8, bodyY + 4 * panel.step(), rowW, () -> {
                                        PlayPreferences.cycleGlassDisplay();
                                        rebuildWidgets();
                                    });
                        } else {
                            // Claim style (full width)
                            settingsButton(panel, tr("salasasa.settings.claim_style", PlayPreferences.claimStyle().label()), px + 8, bodyY, rowW, () -> {
                                PlayPreferences.toggleClaimStyle();
                                rebuildWidgets();
                            });
                            // Unity-exact mouse shortcuts (一排两个)
                            settingsButton(panel, tr("salasasa.settings.moqie_shortcut", PlayPreferences.moqieShortcut().label()), px + 8, bodyY + panel.step(), halfW, () -> {
                                PlayPreferences.cycleMoqieShortcut();
                                rebuildWidgets();
                            });
                            settingsButton(panel, tr("salasasa.settings.pass_shortcut", PlayPreferences.passShortcut().label()), px + 8 + halfW + 4, bodyY + panel.step(), rightW, () -> {
                                PlayPreferences.cyclePassShortcut();
                                rebuildWidgets();
                            });
                            // Give-up button toggle
                            settingsButton(panel, tr("salasasa.settings.give_up_btn", tr(PlayPreferences.showGiveUpButton() ? "salasasa.ui.on" : "salasasa.ui.off")),
                                    px + 8, bodyY + 2 * panel.step(), panel.compact() ? halfW : rowW, () -> {
                                PlayPreferences.toggleShowGiveUpButton();
                                rebuildWidgets();
                            });
                            settingsButton(panel, tr("salasasa.settings.confirm_discard", tr(PlayPreferences.confirmDiscard() ? "salasasa.ui.on" : "salasasa.ui.off")),
                                    px + 8 + (panel.compact() ? halfW + 4 : 0),
                                    bodyY + (panel.compact() ? 2 : 3) * panel.step(), panel.compact() ? rightW : rowW, () -> {
                                PlayPreferences.toggleConfirmDiscard();
                                c.board.clearDiscardSelection();
                                rebuildWidgets();
                            });
                        }
                        if (settingsTab == 1) {
                            settingsButton(panel, tr("salasasa.settings.voice_character", VoicePacks.label(PlayPreferences.voiceCharacter(), voicePacks)),
                                    px + 8, bodyY + (panel.compact() ? 3 : 4) * panel.step(), rowW, () -> {
                                        PlayPreferences.cycleVoiceCharacter(voicePacks.keySet());
                                        c.syncVoiceCharacter();
                                        rebuildWidgets();
                                    });
                            settingsButton(panel, tr("salasasa.settings.generic_call_voices", tr(PlayPreferences.genericCallVoices()
                                            ? "salasasa.ui.on" : "salasasa.ui.off")),
                                    px + 8, bodyY + (panel.compact() ? 4 : 5) * panel.step(),
                                    panel.compact() ? halfW : rowW, () -> {
                                        PlayPreferences.toggleGenericCallVoices();
                                        rebuildWidgets();
                                    });
                            settingsButton(panel, yakuAnnouncerLabel(), px + 8 + (panel.compact() ? halfW + 4 : 0),
                                    bodyY + (panel.compact() ? 4 : 6) * panel.step(),
                                    panel.compact() ? rightW : rowW, this::toggleYakuAnnouncer);
                            settingsButton(panel, tr("salasasa.settings.voice_gap_ms", PlayPreferences.voiceGapLabel()),
                                    px + 8, bodyY + (panel.compact() ? 5 : 7) * panel.step(),
                                    panel.compact() ? halfW : rowW, () -> {
                                        PlayPreferences.cycleVoiceGapMs();
                                        rebuildWidgets();
                                    });
                        }
                        settingsButton(panel, tr("salasasa.ui.done"), px + 8 + halfW + 4, panel.doneY(), rightW, () -> {
                            settingsOpen = false;
                            rebuildWidgets();
                        });
                    }
                }
                stickerPicker.populate(this);
            }
        }
        if (c.page != SEAT && !inRoom()) {
            panelTop = y - 22;
            titleY = y - 15;
        }
    }

    static String ruleName(JsonObject room) {
        String rule = str(room, "room_rule", "");
        String sub = str(room, "sub_rule", "");
        // Keep the familiar preset names on the two supported Sichuan tables.
        if (sub.equals("sichuan/standard")) return presetName("sichuan");
        if (sub.equals("sichuan/xuezhan_exchange")) return presetName("sichuan_exchange");
        if (!sub.isBlank() && (!sub.endsWith("/standard") || sub.equals(RuleCatalog.NANCHANG_STANDARD))) {
            String key = "salasasa.rule." + sub.replace('/', '.');
            if (net.minecraft.locale.Language.getInstance().has(key)) return tr(key);
        }
        return Component.translatableWithFallback("salasasa.rule." + rule, rule).getString();
    }

    static String presetName(String preset) {
        if (preset.equals("qingque") || preset.equals("hongque")) return tr("salasasa.ranked." + preset);
        if (preset.equals("mleague")) return tr("salasasa.ui.riichi") + " · M.League";
        if (preset.equals("riichi_washizu")) return tr("salasasa.rule.riichi.washizu");
        if (preset.equals("sichuan_doubles")) return tr("salasasa.social.rule.sichuan_doubles");
        if (preset.equals("sichuan_xueliu_exchange")) return tr("salasasa.rule.sichuan.xueliu_exchange");
        if (RuleCatalog.seatCountForPreset(preset) == 3)
            return tr("salasasa.ranked.sanma") + " · " + tr("salasasa.form."
                    + (preset.equals("sanma_tenhou") ? "tenhou" : "majsoul"));
        int index = KEYS.indexOf(preset);
        if (index >= 0) return PlatformText.label(NAMES.get(index));
        return RuleCatalog.byPreset(preset).map(spec -> tr("salasasa.rule."
                + (spec.roomRule().equals("nanchang") ? spec.subRule().replace('/', '.') : spec.roomRule()))).orElse(preset);
    }

    private boolean inRoom() {
        return c.page == SEAT && flag(c.seat, "created");
    }

    private void waitingRoom() {
        panelInset = SeatLobbyLayout.HEADER_PADDING;
        seatButtonHeight = 19;
        int header = panelInset + seatButtonHeight + 7;
        int bodyHeight = Math.min(215, height - header - 18);
        panelTop = (height - bodyHeight - header) / 2;
        int headerY = panelTop + panelInset;
        // Vertically center "salasasa for minecraft" with the header buttons
        titleY = headerY + (seatButtonHeight - font.lineHeight) / 2 + 1;
        y = panelTop + header;
        panelBottom = y + bodyHeight;
        dyeHelpButton(SeatLobbyStyle.CURRENT, headerY);
            boolean host = flag(c.seat, "host");
            boolean locked = flag(c.seat, "playing");
            String editLabel = tr("salasasa.ui.edit_local_rules");
            int editX = x + font.width(title) + 10;
            int maxEditW = Math.max(60, (x + w - 28) - editX);
            int editW = Math.min(maxEditW, font.width(editLabel) + 14);
            var editBtn = seatButton(SeatLobbyStyle.CURRENT, SeatLobbyButton.Role.NORMAL, editLabel,
                    editX, headerY, editW, this::editTableRules);
            editBtn.active = host && !locked;
            if (!editBtn.active) {
                editBtn.setTooltip(Tooltip.create(Component.literal(
                        !host ? tr("salasasa.ui.only_the_host_can_set_the_rules") : tr("salasasa.ui.cannot_edit_rules"))));
            }
        waitingRoom.populate(this, x, y, w, panelBottom);
    }

    private void dyeHelpButton(SeatLobbyStyle style, int top) {
        int helpW = 19;
        var dyeHelp = seatButton(style, SeatLobbyButton.Role.NORMAL, "?", x + w - helpW, top, helpW, () -> {});
        dyeHelp.setTooltip(Tooltip.create(Component.translatable("salasasa.ui.dye_help")));
    }

    private boolean expandedSeats() {
        return c.page == SEAT && !flag(c.seat, "created") && c.seatLayout == SeatLobbyLayout.UNDER;
    }

    private SeatLobbyStyle seatStyle() {
        return expandedSeats() ? c.seatStyle : SeatLobbyStyle.CURRENT;
    }

    private Button seatButton(SeatLobbyStyle style, SeatLobbyButton.Role role, String label,
                              int left, int top, int width, Runnable action) {
        if (style == SeatLobbyStyle.CURRENT)
            return widget(Button.builder(Component.literal(label), button -> action.run())
                    .bounds(left, top, width, seatButtonHeight).build());
        return widget(new SeatLobbyButton(style, role, left, top, width, seatButtonHeight, label, action));
    }

    private void seat() {
        if (flag(c.seat, "created")) {
            waitingRoom();
            return;
        }
        int bodyHeight = c.seatLayout.bodyHeight(), headerY;
        if (expandedSeats()) {
            panelInset = SeatLobbyLayout.HEADER_PADDING;
            seatButtonHeight = SeatLobbyLayout.FOOTER_BUTTON_HEIGHT;
            panelTop = Math.max(2, (height - SeatLobbyLayout.HEADER_HEIGHT - bodyHeight) / 2);
            headerY = panelTop + panelInset;
            y = panelTop + SeatLobbyLayout.HEADER_HEIGHT;
        } else {
            int header = SeatLobbyLayout.HEADER_HEIGHT;
            panelTop = Math.max(2, (height - header - bodyHeight) / 2);
            headerY = panelTop + SeatLobbyLayout.HEADER_PADDING;
            y = panelTop + header;
        }
        int titleBlockHeight = font.lineHeight;
        titleY = headerY + Math.floorDiv(seatButtonHeight - titleBlockHeight, 2) + 1;
        panelBottom = y + bodyHeight;
        var style = seatStyle();
        dyeHelpButton(style, headerY);
        seatLobby.populate(this, style, x, y + 2, w);
        int row = c.seatLayout.footer(y + 2);
        var configure = seatButton(style, SeatLobbyButton.Role.PRIMARY, tr("salasasa.ui.set_game_rules"), x, row, w, this::editTableRules);
        configure.active = flag(c.seat, "host");
        if (!configure.active) configure.setTooltip(Tooltip.create(Component.literal(tr("salasasa.ui.only_the_host_can_set_the_rules"))));
    }

    void previewLayout(SeatLobbyLayout layout) {
        if (c.page == SEAT && !flag(c.seat, "created")) {
            c.seatLayout = layout;
            refresh();
        }
    }

    void editTableRules() {
        c.preset = str(c.seat, "preset", "majsoul");
        if (!RuleCatalog.isVisiblePreset(c.preset)) c.preset = "majsoul";
        c.settings = LobbyRules.tableConfig(c.preset, c.seat.has("options") ? c.seat.getAsJsonObject("options") : new JsonObject());
        int rounds = c.settings.get("gameround").getAsInt();
        c.length = rounds == 4 ? "quanzhuang" : rounds == 3 ? "sanfeng" : rounds == 2 ? "banzhuang" : "dongfeng";
        c.choosingLocalMode = !flag(c.seat, "created");
        c.show(RULES);
    }

    private boolean isLocalCasual() {
        return c.settings != null
                && c.settings.has("local_mode")
                && "casual".equals(c.settings.get("local_mode").getAsString());
    }

    private void addModeCardButton(int bx, int by, int bw, int bh,
                                   String heading, String desc,
                                   int bg, int hoverBg, int border, int accent,
                                   Runnable action) {
        widget(new CompatButton(bx, by, bw, bh, Component.literal(heading), b -> action.run(), n -> n.get()) {
            @Override
            protected void drawButton(GuiGraphics g, int mx, int my, float dt) {
                boolean hov = (isHovered() || isFocused());
                int gx = getX(), gy = getY(), gw = getWidth(), gh = getHeight();
                g.fill(gx - 1, gy - 1, gx + gw + 1, gy + gh + 1, hov ? accent : border);
                g.fill(gx, gy, gx + gw, gy + gh, hov ? hoverBg : bg);
                g.fill(gx, gy, gx + gw, gy + 3, accent);
                g.drawCenteredString(font, heading, gx + gw / 2, gy + 14, accent);
                var lines = font.split(Component.literal(desc), gw - 20);
                int ly = gy + 34;
                for (var line : lines) {
                    g.drawString(font, line, gx + 10, ly, 0xffe4ede9, false);
                    ly += font.lineHeight + 3;
                }
            }
        });
    }

    private void rules() {
        if (c.choosingLocalMode) {
            int bodyH = 206;
            y = Math.max(24, (height - bodyH) / 2);
            panelBottom = y + bodyH;
            int gap = 12;
            int cardW = (w - gap) / 2;
            int cardH = 156;
            addModeCardButton(
                    x, y + 14, cardW, cardH,
                    tr("salasasa.mode.competitive"),
                    tr("salasasa.mode.competitive.desc"),
                    0xff1a2b42, 0xff223857, 0xff4678b4, 0xffffc468,
                    () -> {
                        c.settings.addProperty("local_mode", "competitive");
                        c.settings.addProperty("roundTimerValue", 0);
                        c.settings.addProperty("stepTimerValue", 0);
                        c.choosingLocalMode = false;
                        refresh();
                    });
            addModeCardButton(
                    x + cardW + gap, y + 14, w - cardW - gap, cardH,
                    tr("salasasa.mode.casual"),
                    tr("salasasa.mode.casual.desc"),
                    0xff16332c, 0xff1e453b, 0xff3b9b7a, 0xff70ebb4,
                    () -> {
                        c.settings.addProperty("local_mode", "casual");
                        c.settings.addProperty("roundTimerValue", 0);
                        c.settings.addProperty("stepTimerValue", 0);
                        c.choosingLocalMode = false;
                        refresh();
                    });
            int qW = w / 4;
            button(tr("salasasa.ui.table"), x + w - qW, panelBottom - 24, qW, () -> {
                c.choosingLocalMode = false;
                c.show(SEAT);
            });
            return;
        }
        y = Math.max(23, (height - 300) / 2);
        panelBottom = Math.min(height - 15, y + 300);
        int half = w / 2;
        rulePicker.populate(this, font, x, y, w);
        // Initialize Unity-style conditional toggles: 复现牌山 (use_custom_seed) & 修改起和番 (custom_hepai_limit)
        if (!c.settings.has("use_custom_seed")) {
            String seedVal = str(c.settings, "random_seed", "0");
            c.settings.addProperty("use_custom_seed", !seedVal.isBlank() && !seedVal.equals("0"));
        }
        boolean hasHepaiLimit = c.settings.has("hepai_limit");
        if (hasHepaiLimit && !c.settings.has("custom_hepai_limit")) {
            int defLimit = LobbyRules.isSichuanPreset(c.preset) ? 0 : 8;
            c.settings.addProperty("custom_hepai_limit", c.settings.get("hepai_limit").getAsInt() != defLimit);
        }
        boolean customSeedOn = flag(c.settings, "use_custom_seed");
        boolean customHepaiOn = hasHepaiLimit && flag(c.settings, "custom_hepai_limit");

        var options = new ArrayList<Option>();
        c.settings
                .entrySet()
                .forEach(
                        e -> {
                            String key = e.getKey();
                            if (!RoomRuleSummary.showsEditorOption(c.settings, key)) return;
                            if (key.equals("bot_speed") && !flag(c.seat, "created")) return;
                            if ((key.equals("roundTimerValue") || key.equals("stepTimerValue"))) return;
                            if (e.getValue().isJsonPrimitive()) options.add(basicOption(key));
                        });
        // Unity-aligned conditional rows: 复现牌山 -> 随机种子; 修改起和番 -> 起和门槛
        options.add(basicOption("use_custom_seed"));
        if (customSeedOn) options.add(basicOption("random_seed"));
        if (hasHepaiLimit) {
            options.add(basicOption("custom_hepai_limit"));
            if (customHepaiOn) options.add(basicOption("hepai_limit"));
        }
        if (str(c.settings, "sub_rule", "").startsWith("riichi/") && c.settings.has("detailed_config")) {
            options.add(new Option(c.settings, RoomRuleGrid.RIICHI_ADVANCED_KEY, tr("salasasa.ui.advanced_settings"), null, null));
            if (riichiAdvancedOpen) {
                for (var raw : LobbyRules.riichiOptions()) {
                    var o = raw.getAsJsonObject();
                    if (!RoomRuleSummary.showsOption(c.settings, str(o, "key", ""))) continue;
                    options.add(
                            new Option(
                                    c.settings.getAsJsonObject("detailed_config"),
                                    str(o, "key", ""),
                                    PlatformText.label(str(o, "label", "")),
                                    o.getAsJsonArray("values"),
                                    o.getAsJsonArray("choices")));
                }
            }
        }
        int footer = panelBottom - 24;
        // Room name sits directly below 局制 (length row)
        int rnLabelW = font.width(tr("salasasa.ui.room_name")) + 6;
        int rnX = rulePicker.roomNameX() + rnLabelW;
        int rnY = rulePicker.roomNameY();
        int rnAvail = Math.max(80, rulePicker.roomNameWidth() - rnLabelW);
        roomName = field(tr("salasasa.ui.room_name"), draftName == null ? str(c.settings, "roomname", "Minecraft") : draftName);
        roomName.setX(rnX);
        roomName.setY(rnY);
        roomName.setResponder(text -> clearRuleError());
        roomName.setWidth(rnAvail);
        ruleGrid.populate(this, options, rulePicker.optionsX(), rulePicker.optionsY(), rulePicker.optionsWidth(), footer - 5);

        // Bottom bar: start from midpoint, right half split equally into [返回牌桌/返回] (1/4) and [创建房间] (1/4)
        int rightStart = x + half;
        int gap = 4;
        int qW = (w - half - gap) / 2;
            if (!flag(c.seat, "created")) {
                button(tr("salasasa.ui.switch_mode"), x, footer, 78, () -> {
                    c.choosingLocalMode = true;
                    refresh();
                });
            }
            button(
                    flag(c.seat, "created") ? tr("salasasa.ui.back_to_room") : tr("salasasa.ui.table"),
                    rightStart,
                    footer,
                    qW,
                    () -> {
                        c.choosingLocalMode = false;
                        c.show(SEAT);
                    });
            button(
                    flag(c.seat, "created") ? tr("salasasa.ui.save_rules") : tr("salasasa.ui.create_room"),
                    rightStart + qW + gap,
                    footer,
                    w - half - qW - gap,
                    () -> {
                        if (!validSeed()) return;
                        var j = new JsonObject();
                        j.addProperty("preset", c.preset);
                        var opts = LobbyRules.effectiveRoom(c.settings.deepCopy());
                        if (!flag(opts, "use_custom_seed")) opts.addProperty("random_seed", "0");
                        opts.remove("use_custom_seed");
                        opts.remove("custom_hepai_limit");
                        opts.addProperty("roomname", roomName.getValue());
                        for (var pair :
                                Map.of(
                                                "gameround",
                                                "game_round",
                                                "stepTimerValue",
                                                "step_timer",
                                                "roundTimerValue",
                                                "round_timer")
                                        .entrySet())
                            if (opts.has(pair.getKey()))
                                opts.add(pair.getValue(), opts.remove(pair.getKey()));
                        j.add("options", opts);
                        c.local(flag(c.seat, "created") ? "configure" : "createLocalRoom", j);
                    });
    }

    void applyRulePreset(String preset, boolean preserveLength) {
        clearRuleError();
        int rounds = c.settings.get("gameround").getAsInt();
        String prevMode = c.settings.has("local_mode") ? c.settings.get("local_mode").getAsString() : null;
        c.preset = preset;
        c.settings = LobbyRules.tableConfig(preset, new JsonObject());
        if (prevMode != null) {
            c.settings.addProperty("local_mode", prevMode);
            if ("casual".equals(prevMode)) {
                c.settings.addProperty("roundTimerValue", 0);
                c.settings.addProperty("stepTimerValue", 0);
            }
        }
        if (preserveLength && !RuleCatalog.NANCHANG_STANDARD.equals(str(c.settings, "sub_rule", ""))) {
            if (RuleCatalog.seatCountForPreset(preset) == 3) rounds = Math.min(rounds, 2);
            c.settings.addProperty("gameround", rounds);
        }
        else rounds = c.settings.get("gameround").getAsInt();
        c.length = rounds == 4 ? "quanzhuang" : rounds == 3 ? "sanfeng" : rounds == 2 ? "banzhuang" : "dongfeng";
        ruleGrid.reset();
        refresh();
    }

    void openRuleGuide() {
        RenderCompat.setScreen(minecraft, new MahjongHelpScreen(this,
                "shanxi".equals(c.preset) ? "shanxi" : "riichi"));
    }

    private boolean validSeed() {
        clearRuleError();
        if (roomName != null && roomName.getValue().isBlank()) return rejectRules(tr("salasasa.ui.enter_a_room_name"));
        String invalid = ruleGrid.invalidSetting();
        if (invalid != null) return rejectRules(invalid + tr("salasasa.ui.requires_a_whole_number"));
        String seed = str(c.settings, "random_seed", "");
        if (seed.isEmpty() || seed.equals("0") || seed.matches("(?i)(0x)?[0-9a-f]{64}"))
            return true;
        return rejectRules(tr("salasasa.ui.enter_0_or_a_64_digit_hexadecimal_seed_label"));
    }

    private boolean rejectRules(String reason) {
        c.message = ruleError = reason;
        return false;
    }

    void clearRuleError() {
        if (!ruleError.isEmpty() && c.message.equals(ruleError)) c.message = "";
        ruleError = "";
    }

    void clearNumberError(String label) {
        if (label != null && ruleError.equals(label + tr("salasasa.ui.requires_a_whole_number"))) clearRuleError();
    }

    private Option basicOption(String key) {
        var washizuChoices = switch (key) {
            case LobbyRules.WASHIZU_TRANSPARENCY_MODE -> LobbyRules.WASHIZU_TRANSPARENT_COUNTS;
            case LobbyRules.WASHIZU_BLOOD_LIMIT -> LobbyRules.WASHIZU_BLOOD_LIMITS;
            default -> List.<Integer>of();
        };
        if (!washizuChoices.isEmpty()) {
            var ids = new JsonArray();
            var names = new JsonArray();
            for (int choice : washizuChoices) {
                ids.add(choice);
                names.add(key.equals(LobbyRules.WASHIZU_TRANSPARENCY_MODE)
                        ? tr("salasasa.washizu.transparency." + choice)
                        : tr("salasasa.washizu.cc", choice));
            }
            return new Option(c.settings, key, tr("salasasa.rule." + key), ids, names);
        }
        var choices = RoomRuleSummary.shanxiChoices(key);
        if (!choices.isEmpty()) {
            var ids = new JsonArray();
            var names = new JsonArray();
            for (String choice : choices) {
                ids.add(choice);
                names.add(PlatformText.label(RoomRuleSummary.value(c.settings, key, new com.google.gson.JsonPrimitive(choice))));
            }
            return new Option(c.settings, key, PlatformText.label(RoomRuleSummary.label(key)), ids, names);
        }
        if (key.equals("cuohe_type")) {
            var ids = new JsonArray();
            ids.add(0);
            ids.add(1);
            var names = new JsonArray();
            names.add(tr("salasasa.ui.cuohe_distribute"));
            names.add(tr("salasasa.ui.cuohe_penalty_only"));
            return new Option(c.settings, key, PlatformText.label(RoomRuleSummary.label(key)), ids, names);
        }
        String[] values =
                switch (key) {
                    case "jinluo_weather" ->
                            new String[] {
                                "dragon_pairs",
                                "seat_round_winds",
                                "terminal_pairs",
                                "all_simples",
                                "missing_suit",
                                "consecutive_pairs",
                                "same_rank_pairs",
                                "four_of_a_kind"
                            };
                    case "hepai_way" -> c.preset.equals("hongque")
                            ? new String[] {"multi_ron", "head_bump"}
                            : new String[] {"head_bump", "multi_ron", "three_ron_abort"};
                    case "bot_speed" -> new String[] {"instant", "fast", "medium", "slow"};
                    default -> null;
                };
        if (values == null) {
            String optLabel = switch (key) {
                case "use_custom_seed" -> tr("salasasa.rule.use_custom_seed");
                case "custom_hepai_limit" -> tr("salasasa.rule.custom_hepai_limit");
                default -> PlatformText.label(RoomRuleSummary.label(key));
            };
            return new Option(c.settings, key, optLabel, null, null);
        }
        String[] labels = switch (key) {
                    case "jinluo_weather" -> new String[] {
                            tr("salasasa.ui.dragon_pairs_2"), tr("salasasa.ui.seat_and_round_wind_label"), tr("salasasa.ui.terminal_pairs_3"), tr("salasasa.fan.all_simples"), tr("salasasa.ui.no_honors_and_a_missing_suit_label"), tr("salasasa.ui.consecutive_pairs"), tr("salasasa.ui.matching_pairs"), tr("salasasa.fan.tile_hog")
                        };
                    case "bot_speed" -> new String[] {tr("salasasa.ui.instant"), tr("salasasa.ui.fast"), tr("salasasa.ui.medium"), tr("salasasa.ui.slow")};
                    case "hepai_way" -> c.preset.equals("hongque")
                            ? new String[] {tr("salasasa.ui.multiple_discard_winners"), tr("salasasa.ui.head_bump")}
                            : new String[] {tr("salasasa.ui.head_bump"), tr("salasasa.ui.multiple_discard_winners"), tr("salasasa.ui.triple_ron_draw")};
                    default -> throw new IllegalArgumentException(key);
                };
        var ids = new JsonArray();
        var names = new JsonArray();
        for (int i = 0; i < values.length; i++) {
            ids.add(values[i]);
            names.add(labels[i]);
        }
        return new Option(c.settings, key, PlatformText.label(RoomRuleSummary.label(key)), ids, names);
    }

    record Option(
            JsonObject owner, String key, String label, JsonArray values, JsonArray choices) {}

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (c.page == GAME && (leaveConfirmOpen || c.board.hasBlockingResultOverlay())) {
            super.mouseClicked(mx, my, button);
            return true;
        }
        if (c.page == GAME && c.board.seatMenuOpen() >= 0)
            for (Button item : seatMenuButtons) if (GuiCompat.mouseClicked(item, mx, my, button)) return true;
        if (c.page == GAME && stickerPicker.click(this, mx, my, button)) return true;
        if (choices.click(this, mx, my, button)) return true;
        if (c.page == RULES && button == 0 && ruleGrid.press(mx, my)) return true;
        if (c.page == GAME && c.board.pointAtCurrentWait(mx, my, width, height)) return true;
        if (super.mouseClicked(mx, my, button)) {
            choices.focus(this);
            return true;
        }
        if (c.page == GAME) {
            if (button == 0 && c.board.clickNameplate(mx, my, width, height)) {
                settingsOpen = false;
                voteOpen = false;
                lastEmptyClickAt = 0;
                return true;
            }
            if (c.board.seatMenuOpen() >= 0) {
                c.board.closeSeatMenu();
                rebuildWidgets();
                return true;
            }
            if (button == 0 && c.board.beginHandPress(mx, my, width, height)) {
                lastEmptyClickAt = 0;
                return true;
            }
            if (button == 0 && c.board.clearDiscardSelection()) rebuildWidgets();
            if (!settingsOpen && !voteOpen) {
                if (button == 1 && c.board.handleMouseShortcut(true)) {
                    lastEmptyClickAt = 0;
                    return true;
                }
                if (button == 0) {
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - lastEmptyClickAt <= 350L) {
                        lastEmptyClickAt = 0;
                        if (c.board.handleMouseShortcut(false)) return true;
                    } else {
                        lastEmptyClickAt = nowMs;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (leaveConfirmOpen) return true;
        if (c.page == GAME && c.board.hasBlockingResultOverlay()) {
            c.board.scrollResult(vertical);
            return true;
        }
        if (choices.scroll(this, vertical)) return true;
        if (c.page == RULES && ruleGrid.scroll(mx, my, vertical)) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (leaveConfirmOpen) return true;
        if (c.page == GAME && button == 0 && c.board.dragHand(mx, my, width, height)) return true;
        if (c.page == RULES && ruleGrid.drag(my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (leaveConfirmOpen) return true;
        if (c.page == GAME && button == 0 && c.board.releaseHand(mx, my, width, height)) return true;
        if (c.page == RULES && ruleGrid.release()) return true;
        return super.mouseReleased(mx, my, button);
    }

    EditBox optionField(int left, int top, int width, String label) {
        return addRenderableWidget(new EditBox(font, left, top, width, 19, Component.literal(label)));
    }

    private int rightOverlayWidth() {
        var overlay = rightOverlay();
        return overlay == null ? 0 : width - overlay.x() - 6;
    }

    record SettingsPanel(WashizuBloodHud.Bounds bounds, int bodyY, int step, int doneY, boolean compact) {
        int buttonHeight() { return step - 3; }

        WashizuBloodHud.Bounds outerBounds() {
            return panelBorder(bounds);
        }
    }

    private static WashizuBloodHud.Bounds panelBorder(WashizuBloodHud.Bounds box) {
        return new WashizuBloodHud.Bounds(box.x() - 1, box.y() - 1, box.width() + 2, box.height() + 2);
    }

    static SettingsPanel settingsPanel(int width, int height, int tab) {
        boolean compact = height < 275;
        int panelWidth = compact ? Math.min(276, Math.max(144, width - 184)) : 276;
        int x = Math.max(6, compact ? (width - panelWidth) / 2 : width - panelWidth - 6);
        int step = compact ? 16 : 23;
        int body = compact ? 29 : 31;
        int rows = tab == 1 && !compact ? 9 : 6;
        int panelHeight = body + rows * step + 3;
        int y = compact ? Math.clamp(height - panelHeight - 25, 28, 88) : 28;
        return new SettingsPanel(new WashizuBloodHud.Bounds(x, y, panelWidth, panelHeight),
                y + body, step, y + body + (rows - 1) * step, compact);
    }

    private Button settingsButton(SettingsPanel panel, String label, int x, int y, int width, Runnable action) {
        var result = button(label, x, y, width, action);
        result.setHeight(panel.buttonHeight());
        if (panel.compact() && font.width(label) > width - 8) result.setTooltip(Tooltip.create(Component.literal(label)));
        return result;
    }

    private WashizuBloodHud.Bounds rightOverlay() {
        if (settingsOpen) return settingsPanel(width, height, settingsTab).bounds();
        return c.tools.mayVote() && (voteOpen || c.tools.isVoteActive())
                ? new WashizuBloodHud.Bounds(Math.max(6, width - 196 - 6), 28, 196, voteHeight()) : null;
    }

    private int voteHeight() {
        return switch (str(c.tools.vote, "phase", "idle")) {
            case "voting", "resume_voting", "paused" -> 56;
            default -> 46;
        };
    }

    private void renderGlassHud(GuiGraphics g, List<WashizuBloodHud.Bounds> occupied) {
        c.board.addGlassHudObstacles(occupied, font, width, height, rightOverlayWidth());
        for (var child : children()) {
            if (child instanceof AbstractWidget widget && widget.visible)
                occupied.add(new WashizuBloodHud.Bounds(widget.getX() - 1, widget.getY() - 1,
                        widget.getWidth() + 2, widget.getHeight() + 2));
        }
        var card = rightOverlay();
        if (card != null) occupied.add(panelBorder(card));
        if (seatMenuBounds != null && c.board.seatMenuOpen() >= 0)
            occupied.add(new WashizuBloodHud.Bounds(seatMenuBounds.x() - 1, seatMenuBounds.y() - 1,
                    seatMenuBounds.width() + 2, seatMenuBounds.height() + 2));
        for (int relative : new int[]{2, 3, 1}) {
            int seat = (c.board.viewer + relative) % 4;
            var faces = c.board.publicGlassHudFaces(seat);
            if (faces.isEmpty()) continue;
            var slot = c.board.scoreSlot(seat, width, height);
            String name = tr("salasasa.ui.eswn").charAt(seat) + " " + c.board.seatName(seat);
            var strip = WashizuGlassHud.place(relative, faces.size(), font.width(name), font.lineHeight,
                    width, height, slot, occupied);
            if (strip == null) continue;
            WashizuGlassHud.draw(g, font, strip, name, faces);
            occupied.add(strip.bounds());
        }
    }

    static WashizuBloodHud.Bounds placeSeatMenu(SeatCompass.Slot slot, int width, int height, int rows,
                                               WashizuBloodHud.Bounds meter) {
        int menuWidth = 96, menuHeight = 20 + rows * 21;
        int right = slot.x() + slot.width() + 4;
        int left = Math.max(6, slot.x() - menuWidth - 4);
        int x = right + menuWidth <= width - 6 ? right : left;
        int maxY = Math.max(1, height - menuHeight - 6);
        int y = Math.clamp(slot.y(), Math.min(28, maxY), maxY);
        var menu = new WashizuBloodHud.Bounds(x, y, menuWidth, menuHeight);
        if (meter == null) return menu;
        // Allow for the menu's one-pixel border.
        var gap = new WashizuBloodHud.Bounds(meter.x() - 1, meter.y() - 1,
                meter.width() + 2, meter.height() + 2);
        if (!menu.intersects(gap)) return menu;
        int below = gap.bottom() + WashizuBloodHud.GAP;
        if (below <= maxY) return new WashizuBloodHud.Bounds(x, below, menuWidth, menuHeight);
        int leftEdge = gap.x() - WashizuBloodHud.GAP;
        int rightEdge = gap.right() + WashizuBloodHud.GAP;
        int leftWidth = leftEdge - 6;
        int rightWidth = width - 6 - rightEdge;
        if (leftWidth >= menuWidth)
            return new WashizuBloodHud.Bounds(leftEdge - menuWidth, y, menuWidth, menuHeight);
        if (rightWidth >= menuWidth)
            return new WashizuBloodHud.Bounds(rightEdge, y, menuWidth, menuHeight);
        int above = gap.y() - menuHeight - WashizuBloodHud.GAP;
        if (above >= 1) return new WashizuBloodHud.Bounds(x, above, menuWidth, menuHeight);
        if (Math.max(leftWidth, rightWidth) >= 44) {
            // On short and narrow screens keep the rows visible and let their labels truncate.
            if (leftWidth >= rightWidth) return new WashizuBloodHud.Bounds(6, y, leftWidth, menuHeight);
            return new WashizuBloodHud.Bounds(rightEdge, y, rightWidth, menuHeight);
        }
        return new WashizuBloodHud.Bounds(x, below, menuWidth, menuHeight);
    }

    private boolean canKickBot(int seat) {
        return c.board.isBotSeat(seat)
                && (!c.seat.has("manageMatchBots") || SalasasaClient.flag(c.seat, "manageMatchBots"));
    }

    void leave() {
        if (c.pos != null) SatoriClient.sendLeave();
        c.detachTable();
        RenderCompat.setScreen(minecraft, null);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (leaveConfirmOpen) {
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
                closeLeaveConfirm();
                return true;
            }
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || key == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
                leaveConfirmOpen = false;
                leave();
                return true;
            }
            return true;
        }
        if (c.page == GAME && stickerPicker.key(this, key, scanCode, modifiers)) return true;
        if (choices.key(this, key, scanCode, modifiers)) return true;
        if (key == KEY_LSHIFT) {
            if (c.page == SEAT) {
                leave();
                return true;
            }
            if (c.page == GAME) {
                openLeaveConfirm();
                rebuildWidgets();
                return true;
            }
        }
        if (c.page == SEAT && !flag(c.seat, "created") && c.seatLayout == SeatLobbyLayout.UNDER
                && key == com.mojang.blaze3d.platform.InputConstants.KEY_F7) {
            c.seatStyle = c.seatStyle.next();
            refresh();
            return true;
        }
        if (c.page == SEAT && !flag(c.seat, "created") && key == com.mojang.blaze3d.platform.InputConstants.KEY_F6) {
            previewLayout(c.seatLayout.next());
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (c.page == RULES) c.show(SEAT);
        else if (c.page == GAME) {
            if (settingsOpen || voteOpen || c.board.seatMenuOpen() >= 0) {
                settingsOpen = false;
                voteOpen = false;
                c.board.closeSeatMenu();
                rebuildWidgets();
            } else {
                c.board.stopYakuAnnouncement();
                RenderCompat.setScreen(minecraft, new PauseScreen(true));
            }
        } else if (c.page == SEAT) RenderCompat.setScreen(minecraft, new PauseScreen(true));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        c.board.cancelHandDrag(true);
        c.board.clearHover();
        c.board.clearDiscardSelection();
        super.removed();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {}

    private String yakuAnnouncerLabel() {
        return tr("mahjong_voices.settings.yaku_announcer",
                tr(PlayPreferences.voiceYakuAnnouncer() ? "salasasa.ui.on" : "salasasa.ui.off"));
    }

    private void toggleYakuAnnouncer() {
        PlayPreferences.toggleVoiceYakuAnnouncer();
        if (!PlayPreferences.voiceYakuAnnouncer()) c.board.stopYakuAnnouncement();
        rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float t) {
        List<WashizuBloodHud.Bounds> glassObstacles = null;
        if (c.page == GAME) {
            if (leaveConfirmOpen) {
                c.board.render(g, font, width, height, -1, -1);
                renderLeaveConfirm(g, mx, my, t);
                return;
            }
            c.board.hover(mx, my, width, height);
            if (c.board.showsGlassHud()) glassObstacles = new ArrayList<>();
            c.board.render(g, font, width, height, mx, my, rightOverlayWidth(), glassObstacles);
            if (c.board.hasBlockingResultOverlay()) {
                c.board.renderTopOverlay(g, font, width, height);
                super.render(g, mx, my, t);
                return;
            }
            if (!c.board.hasBlockingResultOverlay()) {
                if (settingsOpen) {
                var panel = settingsPanel(width, height, settingsTab).bounds();
                int pw = panel.width();
                int ph = panel.height();
                int px = panel.x();
                int py = panel.y();
                int rowW = pw - 16;
                int halfW = (rowW - 4) / 2;
                g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xff466273);
                g.fill(px, py, px + pw, py + ph, 0xf0172530);
                g.fill(px, py, px + pw, py + 2, 0xffffa63a);
                g.fill(px + 8, py + 27, px + pw - 8, py + 28, 0xff364f5e);
                int ulX = settingsTab == 0 ? (px + 8) : (px + 8 + halfW + 4);
                int ulW = settingsTab == 0 ? halfW : (rowW - halfW - 4);
                g.fill(ulX, py + 26, ulX + ulW, py + 28, 0xffffa63a);
            } else if (c.tools.mayVote() && (voteOpen || c.tools.isVoteActive())) {
                int vw = 196;
                String vPhase = str(c.tools.vote, "phase", "idle");
                String vKind = str(c.tools.vote, "vote_type", "");
                int vh = voteHeight();
                int vx = Math.max(6, width - vw - 6);
                int vy = 28;
                g.fill(vx - 1, vy - 1, vx + vw + 1, vy + vh + 1, 0xff466273);
                g.fill(vx, vy, vx + vw, vy + vh, 0xf0172530);
                g.fill(vx, vy, vx + vw, vy + 2, 0xffffa63a);
                int sec = c.tools.voteRemainingSeconds();
                String vTitle = switch (vPhase) {
                    case "voting" -> tr("end".equals(vKind) ? "salasasa.vote.end_title" : "salasasa.vote.pause_title") + (sec > 0 ? " (" + sec + "s)" : "");
                    case "resume_voting" -> tr("salasasa.vote.resume_title") + (sec > 0 ? " (" + sec + "s)" : "");
                    case "paused" -> tr("salasasa.vote.paused_title") + (sec > 0 ? " (" + sec + "s)" : "");
                    case "end_countdown" -> tr("salasasa.vote.end_countdown") + (sec > 0 ? " (" + sec + "s)" : "");
                    case "resume_countdown" -> tr("salasasa.vote.resume_countdown") + (sec > 0 ? " (" + sec + "s)" : "");
                    case "rejected" -> tr("salasasa.vote.rejected_title");
                    default -> tr("salasasa.vote.start_local");
                };
                g.drawString(font, vTitle, vx + 8, vy + 6, 0xffffd479, false);
                if (vPhase.equals("voting") || vPhase.equals("resume_voting")) {
                    g.drawString(font, tr("salasasa.vote.choose_prompt"), vx + 8, vy + 18, 0xffd0e0dc, false);
                }
            }
            int menuSeat = c.board.seatMenuOpen();
            if (menuSeat >= 0 && menuSeat < 4 && seatMenuBounds != null) {
                int mw = seatMenuBounds.width();
                int mh = seatMenuBounds.height();
                int pmx = seatMenuBounds.x();
                int pmy = seatMenuBounds.y();
                g.fill(pmx - 1, pmy - 1, pmx + mw + 1, pmy + mh + 1, 0xff466273);
                g.fill(pmx, pmy, pmx + mw, pmy + mh, 0xf2172530);
                g.fill(pmx, pmy, pmx + mw, pmy + 2, 0xffffa63a);
                String hdr = (c.board.isEmptySeat(menuSeat)) ? tr("salasasa.ui.add_bot") : c.board.seatName(menuSeat);
                g.drawString(font, font.plainSubstrByWidth(hdr, mw - 10), pmx + 5, pmy + 5, 0xffffd479, false);
            }
            if (c.board.active && !c.board.finished()) renderLeaveHint(g);
            }
            c.board.renderTopOverlay(g, font, width, height);
        } else {
            var style = seatStyle();
            int left = x - panelInset, right = x + w + panelInset;
            if (c.page == RULES && !c.choosingLocalMode) {
                boolean casual = isLocalCasual();
                int panelBg = casual ? 0xee132b25 : 0xee162436;
                int accent = casual ? 0xff68e0a8 : 0xffffc468;
                int border = casual ? 0xff3b9b7a : 0xff4678b4;
                g.fill(left - 1, panelTop - 1, right + 1, panelBottom + 1, border);
                g.fill(left, panelTop, right, panelBottom, panelBg);
                g.fill(left, panelTop, right, panelTop + 2, accent);
            } else if (style == SeatLobbyStyle.CURRENT) {
                g.fill(left, panelTop, right, panelBottom, style.surface.panel());
            } else {
                style.drawPanel(g, left, panelTop, right, panelBottom, y);
            }
            int titleX = expandedSeats() ? x + (seatButtonHeight - font.lineHeight) / 2 + 1 : x;
            g.drawString(font, title, titleX, titleY, 0xffffffff, false);
            if (c.page == RULES) {
                String badge = c.choosingLocalMode ? tr("salasasa.ui.choose_local_mode") : tr(isLocalCasual() ? "salasasa.mode.casual" : "salasasa.mode.competitive");
                int badgeCol = c.choosingLocalMode ? 0xffbecdc8 : (isLocalCasual() ? 0xff70ebb4 : 0xffffc468);
                g.drawString(font, badge, x + w - font.width(badge), titleY, badgeCol, false);
            }
            if (c.page == RULES && !c.choosingLocalMode) {
                rulePicker.render(g, font);
                ruleGrid.render(g, font);
            }
            if (inRoom()) waitingRoom.render(g, font);
            else if (c.page == SEAT) seatLobby.render(g, font);
            if (c.page == SEAT) renderLeaveHint(g);
        }
        super.render(g, mx, my, t);
        choices.render(g, mx, my, t);
        if (c.page == GAME && !stickerPicker.open())
            c.board.renderHints(g, font, width, height, mx, my, glassObstacles);
        if (glassObstacles != null && c.board.showsGlassHud()) renderGlassHud(g, glassObstacles);
        if (!c.message.isBlank())
            g.drawString(
                    font,
                    font.plainSubstrByWidth(PlatformText.statusLine(c.message).getString(), width - 14),
                    7,
                    height - 10,
                    0xffffdb99,
                    true);
    }

    private void renderLeaveHint(GuiGraphics graphics) {
        graphics.drawString(font, tr("salasasa.ui.leave_hint"), 6, height - 36, 0xcce4ede9, true);
    }
}
