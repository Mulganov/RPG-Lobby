package com.mgames.minecraft.rpg.lobby;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

final class DonateBook {
    record Button(String label, String url, String page, String buy, String request) {}
    record Order(String id, String key) {}
    record Page(String title, String site, String packHash, long platinum, String message, boolean purchases, Order pending, List<Button> buttons, String page) {}

    private boolean requested;
    private volatile boolean illustrated;
    private int generation;

    void show(JavaPlugin plugin, Player player, Page page, String requestedPage, int spread,
              BiConsumer<Map<String, String>, Integer> select){
        String screen = page.page() == null ? requestedPage : page.page();
        String readPage = "claim".equals(screen) ? "home" : screen;
        int lastSpread = Math.max(0, (page.buttons().size() - 1) / PAGE_SIZE);
        int index = screen.equals(requestedPage) ? Math.clamp(spread, 0, lastSpread) : 0;
        int current = ++generation;
        if (!requested && page.site().startsWith("https://") && page.packHash() != null){
            requested = true;
            ResourcePackInfo pack = ResourcePackInfo.resourcePackInfo()
                    .uri(URI.create(page.site() + "/assets/donate-book.zip?v=" + page.packHash()))
                    .hash(page.packHash()).build();
            player.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(pack).replace(false)
                    .required(false).prompt(Component.text("Оформление торговой книги BuildBorn"))
                    .callback((id, status, audience) -> {
                        if (status.intermediate()){
                            return;
                        }
                        illustrated = status == ResourcePackStatus.SUCCESSFULLY_LOADED;
                        player.getScheduler().run(plugin, task -> {
                            if (generation == current){
                                render(plugin, player, page, readPage, index, select);
                            }
                        }, null);
                    }).build());
            player.getScheduler().runDelayed(plugin, task -> {
                if (generation == current){
                    render(plugin, player, page, readPage, index, select);
                }
            }, null, 120L);
            return;
        }

        render(plugin, player, page, readPage, index, select);
    }

    private record Entry(String label, ClickEvent click) {}

    private static final Key FONT = Key.key("bb_store", "book");
    private static final int PAGE_SIZE = 6;
    private static final int PAGE_WIDTH = 160;
    private static final int GLYPH_ADVANCE = PAGE_WIDTH + 1;
    // The dialog reserves 4 px on either side of the text, and each tile
    // advances one extra pixel before its spacing glyph moves the cursor back.
    private static final int SPREAD_MESSAGE_WIDTH = GLYPH_ADVANCE + PAGE_WIDTH + 8;

    private void render(JavaPlugin plugin, Player player, Page page, String readPage, int index,
                        BiConsumer<Map<String, String>, Integer> select){
        int current = ++generation;
        int spreads = Math.max(1, (page.buttons().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int start = index * PAGE_SIZE;
        List<Entry> visible = new ArrayList<>();
        for (Button button: page.buttons().subList(start, Math.min(start + PAGE_SIZE, page.buttons().size()))){
            ClickEvent click;
            if (button.url() != null){
                click = ClickEvent.openUrl(button.url());
            }else{
                Map<String, String> input = button.buy() == null ? Map.of("page", button.page())
                        : Map.of("buy", button.buy(), "request", button.request());
                click = action(plugin, player, current, "Назад".equals(button.label()) || "home".equals(button.page()), () -> select.accept(input, 0));
            }
            visible.add(new Entry(button.label(), click));
        }
        Entry prev = index == 0 ? null : new Entry("← Назад", action(plugin, player, current, true,
                () -> select.accept(Map.of("page", readPage), index - 1)));
        Entry next = index + 1 >= spreads ? null : new Entry("Дальше →", action(plugin, player, current, false,
                () -> select.accept(Map.of("page", readPage), index + 1)));
        List<DialogBody> body = new ArrayList<>();
        List<ActionButton> buttons = new ArrayList<>();
        if (illustrated){
            body.add(DialogBody.plainMessage(spread(page, visible, prev, next, index, 0), SPREAD_MESSAGE_WIDTH));
        }else{
            body.add(DialogBody.plainMessage(Component.text(page.title() + "   •   " + page.platinum()
                    + " пл.   •   " + (index + 1) + "/" + spreads, NamedTextColor.GOLD)));
            for (Entry entry: visible){
                buttons.add(button(entry));
            }
            if (prev != null){
                buttons.add(button(prev));
            }
            if (next != null){
                buttons.add(button(next));
            }
        }
        buttons.add(button(new Entry("Обновить", action(plugin, player, current, false,
                () -> select.accept(Map.of("page", readPage), index)))));
        if (page.message() != null){
            body.add(DialogBody.plainMessage(Component.text(page.message(), NamedTextColor.YELLOW), 300));
        }
        if (!page.purchases()){
            body.add(DialogBody.plainMessage(Component.text("Покупки за платину доступны в основном лобби и PROD BuildBorn."), 300));
        }
        DialogBase base = DialogBase.builder(Component.text("Магазин BuildBorn", NamedTextColor.GOLD))
                .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).build();
        ClickEvent exit = ClickEvent.callback(audience -> {
            if (audience == player){
                player.getScheduler().run(plugin, task -> {
                    if (generation == current){
                        generation++;
                        player.closeDialog();
                    }
                }, null);
            }
        }, options -> options.uses(1).lifetime(Duration.ofMinutes(5)));
        ActionButton close = ActionButton.create(Component.text("Закрыть книгу"), null, 110, DialogAction.staticAction(exit));
        player.showDialog(Dialog.create(builder -> builder.empty().base(base)
                .type(DialogType.multiAction(buttons).columns(2).exitAction(close).build())));
    }

    private ClickEvent action(JavaPlugin plugin, Player player, int current, boolean backward, Runnable go){
        return ClickEvent.callback(audience -> {
            if (audience != player){
                return;
            }
            player.getScheduler().run(plugin, task -> {
                if (current != generation){
                    return;
                }
                int turn = ++generation;
                player.playSound(player.getLocation(), "minecraft:item.book.page_turn", 0.65f, 1f);
                if (!illustrated){
                    go.run();
                    return;
                }
                for (int frame = 1; frame <= 3; frame++){
                    final int image = backward ? 4 - frame : frame;
                    player.getScheduler().runDelayed(plugin, tick -> {
                        if (generation == turn){
                            DialogBase base = DialogBase.builder(Component.text("Магазин BuildBorn"))
                                    .pause(false).canCloseWithEscape(true)
                                    .body(List.of(DialogBody.plainMessage(spread(null, List.of(), null, null, 0, image), SPREAD_MESSAGE_WIDTH))).build();
                            player.showDialog(Dialog.create(builder -> builder.empty().base(base)
                                    .type(DialogType.notice(ActionButton.create(Component.text("Закрыть"), null, 100, null)))));
                        }
                    }, null, frame);
                }
                player.getScheduler().runDelayed(plugin, tick -> {
                    if (generation == turn){
                        go.run();
                    }
                }, null, 4L);
            }, null);
        }, options -> options.uses(1).lifetime(Duration.ofMinutes(5)));
    }

    private static ActionButton button(Entry entry){
        return ActionButton.create(Component.text(entry.label(), NamedTextColor.YELLOW), null, 150,
                DialogAction.staticAction(entry.click()));
    }

    private static Component spread(Page page, List<Entry> entries, Entry prev, Entry next, int index, int frame){
        net.kyori.adventure.text.TextComponent.Builder body = Component.text().font(FONT).shadowColor(net.kyori.adventure.text.format.ShadowColor.none());
        for (int row = 0; row < 16; row++){
            if (row > 0){
                body.append(Component.newline());
            }
            for (int col = 0; col < 2; col++){
                String label = "";
                Entry link = null;
                if (page != null){
                    if (row == 3){
                        label = col == 0 ? page.title() : "Платина · " + page.platinum();
                    }else if (row >= 5 && row < 11){
                        int slot = ((row - 5) / 2) * 2 + col;
                        if (slot < entries.size()){
                            link = entries.get(slot);
                            String text = link.label();
                            // A two-line label leaves room for both the item name and its price.
                            int split = Math.min(17, text.length());
                            if (split < text.length() && text.lastIndexOf(' ', split) > 0){
                                split = text.lastIndexOf(' ', split);
                            }
                            label = (row % 2 == 1 ? text.substring(0, split) : text.substring(split).strip());
                        }
                    }else if (row == 11){
                        link = col == 0 ? prev : next;
                        label = link == null ? "" : link.label();
                    }else if (row == 12){
                        label = Integer.toString(index * 2 + col + 1);
                    }
                }
                if (label.length() > 17){
                    label = label.substring(0, 16) + "…";
                }
                Component tile = Component.text(Character.toString(0xe000 + frame * 32 + row * 2 + col))
                        .append(shift(-GLYPH_ADVANCE));
                int x = (PAGE_WIDTH - label.length() * 8) / 2;
                tile = tile.append(shift(x)).append(Component.text(label,
                        net.kyori.adventure.text.format.TextColor.color(link == null ? 0x55321b : 0x75232a)))
                        .append(shift(PAGE_WIDTH - x - label.length() * 8));
                if (link != null){
                    tile = tile.clickEvent(link.click()).hoverEvent(Component.text(link.label()));
                }
                body.append(tile);
            }
        }
        return body.build();
    }

    private static Component shift(int pixels){
        return Component.text(Character.toString(0xe500 + pixels)).font(FONT);
    }
}
