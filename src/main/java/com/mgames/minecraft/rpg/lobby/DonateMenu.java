package com.mgames.minecraft.rpg.lobby;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

final class DonateMenu {

    record Button(String label, String url, String page, String buy, String request) {}
    record Order(String id, String key) {}
    record Offer(String key, String label, int price) {}
    record Menu(List<Button> tabs, String active, List<Offer> offers, Offer selected, Button quote, boolean paid) {}
    record Page(String title, String site, long platinum, String message, boolean purchases, Order pending,
                List<Button> buttons, String page, Menu menu) {}

    private record Entry(String label, ClickEvent click) {}
    private record Cell(String label, String price, ClickEvent click, int style, int width) {}

    private static final Key FONT = Key.key("bb_store", "menu");
    private static final TextColor INK = TextColor.color(0x29291f);
    private static final int HALF = 192;
    private static final int TAB = 128;
    private static final int WIDTH = HALF * 2 + 9;
    private static final int LIST_SIZE = 3;
    private static final int FRAME = 0;
    private static final int SURFACE = 1;
    private static final int BUTTON = 2;
    private static final int SELECTED = 3;
    private static final int GOLD = 4;

    private int generation;

    void show(JavaPlugin plugin, Player player, Page page, String requestedPage, int spread,
              Supplier<Boolean> packLoaded, BiConsumer<Map<String, String>, Integer> select){
        String screen = page.page() == null ? requestedPage : page.page();
        showWhenReady(plugin, player, page, screen, spread, packLoaded, select, ++generation, 20);
    }

    private void showWhenReady(JavaPlugin plugin, Player player, Page page, String screen, int index,
                               Supplier<Boolean> packLoaded, BiConsumer<Map<String, String>, Integer> select,
                               int current, int checksLeft){
        if (generation != current){
            return;
        }

        Boolean ready = packLoaded.get();
        if (ready == null && checksLeft > 0 && page.menu() != null){
            player.getScheduler().runDelayed(plugin, task -> {
                showWhenReady(plugin, player, page, screen, index, packLoaded, select, current, checksLeft - 1);
            }, null, 10L);
            return;
        }

        render(plugin, player, page, screen, index, select, Boolean.TRUE.equals(ready), false);
    }

    private void render(JavaPlugin plugin, Player player, Page page, String screen, int index,
                        BiConsumer<Map<String, String>, Integer> select, boolean illustrated, boolean confirming){
        int current = ++generation;
        Menu menu = page.menu();
        List<DialogBody> body = new ArrayList<>();
        List<ActionButton> actions = new ArrayList<>();
        boolean topUpShown = false;
        if (menu != null && illustrated){
            body.add(DialogBody.plainMessage(draw(plugin, player, page, screen, index, select, current, confirming), WIDTH));
            for (int i = 6; i < menu.tabs().size(); i++){
                actions.add(button(entry(plugin, player, menu.tabs().get(i), current, select, 0)));
            }
        }else{
            String title = screen.equals("home") ? "Магазин BuildBorn" : page.title();
            body.add(DialogBody.plainMessage(Component.text(title + "  •  " + number(page.platinum()) + " пл.")));
            if (confirming && menu != null && menu.selected() != null && menu.quote() != null){
                body.add(DialogBody.plainMessage(Component.text(
                        "Списать " + number(menu.selected().price()) + " пл. за «" + menu.selected().label() + "»?")));
                actions.add(button(entry(plugin, player, menu.quote(), current, select, index, screen, "Подтвердить")));
                actions.add(button(new Entry("Назад", callback(plugin, player, current,
                        () -> render(plugin, player, page, screen, index, select, false, false)))));
            }else{
                int start = Math.clamp(index, 0, Math.max(0, (page.buttons().size() - 1) / 8)) * 8;
                for (Button item: page.buttons().subList(start, Math.min(start + 8, page.buttons().size()))){
                    if (item.buy() != null){
                        if (menu != null && (menu.paid() || menu.quote() == null)){
                            continue;
                        }
                        if (menu != null && menu.selected() != null){
                            actions.add(button(new Entry(item.label(), callback(plugin, player, current,
                                    () -> render(plugin, player, page, screen, index, select, false, true)))));
                        }else{
                            actions.add(button(entry(plugin, player, item, current, select, index, screen, null)));
                        }
                    }else{
                        actions.add(button(entry(plugin, player, item, current, select, 0)));
                        topUpShown |= page.site() != null && (page.site() + "/shop#platinum").equals(item.url());
                    }
                }
                if (start > 0){
                    actions.add(button(new Entry("Назад", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, index - 1, select, false, false)))));
                }
                if (start + 8 < page.buttons().size()){
                    actions.add(button(new Entry("Дальше", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, index + 1, select, false, false)))));
                }
            }
        }

        if (page.message() != null){
            body.add(DialogBody.plainMessage(Component.text(page.message(), NamedTextColor.YELLOW), WIDTH));
        }
        if (!page.purchases()){
            body.add(DialogBody.plainMessage(Component.text("Покупки за платину доступны в основном лобби и PROD BuildBorn."), WIDTH));
        }
        if (!confirming && !topUpShown && page.site() != null && page.site().startsWith("https://")){
            actions.add(button(new Entry("Пополнить платину ↗", ClickEvent.openUrl(page.site() + "/shop#platinum"))));
        }
        if (page.pending() != null){
            boolean lobby = plugin.getName().equalsIgnoreCase("RPG-Lobby");
            actions.add(button(new Entry(lobby ? "Где забрать покупку" : "Забрать покупку",
                    callback(plugin, player, current, () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0)))));
        }
        if (!confirming){
            actions.add(button(new Entry("Обновить", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", screen), index)))));
        }
        DialogBase base = DialogBase.builder(Component.text("Магазин BuildBorn"))
                .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).build();
        ActionButton close = button(new Entry("Закрыть", callback(plugin, player, current, player::closeDialog)));
        player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(actions.isEmpty()
                ? DialogType.notice(close) : DialogType.multiAction(actions).columns(2).exitAction(close).build())));
    }

    private Component draw(JavaPlugin plugin, Player player, Page page, String screen, int index,
                           BiConsumer<Map<String, String>, Integer> select, int current, boolean confirming){
        Menu menu = page.menu();
        Offer selected = menu.selected();
        List<Offer> offers = menu.offers();
        int maxIndex = Math.max(0, (offers.size() - 1) / LIST_SIZE);
        int offset = Math.clamp(index, 0, maxIndex);
        int start = offset * LIST_SIZE;
        boolean links = offers.isEmpty() && !screen.equals("home");
        List<Button> extra = links ? page.buttons() : List.of();
        ClickEvent back = callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset, select, true, false));
        ClickEvent nextState = null;
        String action = "";
        if (menu.paid()){
            action = "К товарам";
            nextState = callback(plugin, player, current, () -> select.accept(Map.of("page", menu.active()), offset));
        }else if (selected != null && menu.quote() != null){
            if (page.platinum() >= selected.price()){
                if (confirming){
                    action = "Подтвердить";
                    nextState = entry(plugin, player, menu.quote(), current, select, offset, screen, null).click();
                }else{
                    action = "Купить за " + number(selected.price()) + " пл.";
                    nextState = callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, offset, select, true, true));
                }
            }else{
                action = "Недостаточно платины";
            }
        }

        TextComponent.Builder view = Component.text().font(FONT).shadowColor(ShadowColor.none());
        for (int row = 0; row < 23; row++){
            if (row > 0){
                view.append(Component.newline());
            }
            if (row >= 3 && row < 9){
                for (int column = 0; column < 3; column++){
                    int tabIndex = (row - 3) / 3 * 3 + column;
                    Button tab = tabIndex < menu.tabs().size() ? menu.tabs().get(tabIndex) : null;
                    int slice = (row - 3) % 3;
                    int style = tab == null ? SURFACE : java.util.Objects.equals(menu.active(), tab.page()) ? SELECTED : BUTTON;
                    ClickEvent click = tab == null ? null : entry(plugin, player, tab, current, select, 0).click();
                    append(view, new Cell(tab != null && slice == 1 ? tab.label() : "", "", click, style, TAB), slice);
                }
                continue;
            }
            if (row < 3){
                append(view, new Cell(row == 1 ? "Магазин BuildBorn" : "", "", null, FRAME, HALF), row);
                append(view, new Cell(row == 1 ? "Платина · " + number(page.platinum()) : "", "", null, FRAME, HALF), row);
                continue;
            }
            if (row < 18){
                int slot = (row - 9) / 3;
                int slice = (row - 9) % 3;
                if (links && slot < extra.size()){
                    Entry link = entry(plugin, player, extra.get(slot), current, select, 0);
                    append(view, new Cell(slice == 1 ? link.label() : "", "", link.click(), BUTTON, HALF), slice);
                }else if (start + slot < offers.size()){
                    Offer offer = offers.get(start + slot);
                    ClickEvent pick = callback(plugin, player, current,
                            () -> select.accept(Map.of("page", "product/" + offer.key()), offset));
                    int style = selected != null && selected.key().equals(offer.key()) ? SELECTED : BUTTON;
                    append(view, new Cell(slice == 1 ? offer.label() : "", slice == 1 ? number(offer.price()) + " пл." : "",
                            pick, style, HALF), slice);
                }else{
                    append(view, new Cell("", "", null, SURFACE, HALF), slice);
                }

                String detail = switch (row){
                    case 10 -> menu.paid() ? "Покупка оплачена" : confirming ? "Подтвердить покупку"
                            : selected == null ? (links ? page.title() : "Выбери товар") : selected.label();
                    case 11, 12, 13 -> selected != null && !confirming && !menu.paid()
                            ? icon(selected, row - 11) : row != 13 || selected == null ? "" : confirming
                            ? "Цена · " + number(selected.price()) + " пл." : menu.paid() ? selected.label() : "";
                    case 15 -> confirming && selected != null ? "Остаток · " + number(page.platinum() - selected.price()) + " пл." : "";
                    default -> "";
                };
                append(view, new Cell(detail, "", null, SURFACE, HALF), slice);
                continue;
            }
            if (row < 21){
                int slice = row - 18;
                Entry navigation = null;
                if (confirming && slice == 1){
                    navigation = new Entry("Назад", back);
                }else if (!confirming && slice == 0 && offset > 0){
                    navigation = new Entry("← Назад", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, offset - 1, select, true, false)));
                }else if (!confirming && slice == 2 && offset < maxIndex){
                    navigation = new Entry("Дальше →", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, offset + 1, select, true, false)));
                }
                append(view, new Cell(navigation == null ? "" : navigation.label(),
                        "", navigation == null ? null : navigation.click(), SURFACE, HALF), slice);
                append(view, new Cell(slice == 1 ? action : "", "", nextState, nextState == null ? SURFACE : GOLD, HALF), slice);
                continue;
            }
            append(view, new Cell("", "", null, row == 22 ? FRAME : SURFACE, HALF), 1);
            append(view, new Cell("", "", null, row == 22 ? FRAME : SURFACE, HALF), 1);
        }
        return view.build();
    }

    private static void append(TextComponent.Builder view, Cell cell, int slice){
        int width = cell.width();
        int tile = 0xe000 + (width == TAB ? 15 : 0) + cell.style() * 3 + slice;
        String label = fit(cell.label(), (width - 16) / 8 - cell.price().length());
        int textWidth = label.length() == 1 && label.charAt(0) >= 0xe080 && label.charAt(0) <= 0xe08b
                ? 25 : label.length() * 8;
        int start = cell.price().isEmpty() ? (width - textWidth) / 2 : 8;
        Component part = Component.text(Character.toString(tile)).append(shift(-(width + 1)))
                .append(shift(start)).append(Component.text(label, textWidth == 25 ? NamedTextColor.WHITE : INK));
        int used = start + textWidth;
        if (!cell.price().isEmpty()){
            int right = width - 8 - cell.price().length() * 8;
            part = part.append(shift(right - used)).append(Component.text(cell.price(), INK));
            used = right + cell.price().length() * 8;
        }
        part = part.append(shift(width - used));
        if (cell.click() != null){
            part = part.clickEvent(cell.click());
            if (!cell.label().isEmpty()){
                part = part.hoverEvent(Component.text(cell.label()));
            }
        }
        view.append(part);
    }

    private static String icon(Offer offer, int slice){
        String key = offer.key();
        int kind = key.startsWith("gold_") ? 0 : key.startsWith("dice_") ? 1 : key.startsWith("xp_") ? 2 : 3;
        return Character.toString(0xe080 + kind * 3 + slice);
    }

    private static String fit(String text, int limit){
        return text.length() <= limit ? text : text.substring(0, Math.max(0, limit - 1)) + "…";
    }

    private static String number(long value){
        return String.format(Locale.US, "%,d", value).replace(',', ' ');
    }

    private static Component shift(int pixels){
        return Component.text(Character.toString(0xe500 + pixels)).font(FONT);
    }

    private Entry entry(JavaPlugin plugin, Player player, Button item, int current,
                        BiConsumer<Map<String, String>, Integer> select, int index){
        return entry(plugin, player, item, current, select, index, null, null);
    }

    private Entry entry(JavaPlugin plugin, Player player, Button item, int current,
                        BiConsumer<Map<String, String>, Integer> select, int index, String page, String label){
        ClickEvent click;
        if (item.url() != null){
            click = ClickEvent.openUrl(item.url());
        }else if (item.buy() != null){
            Map<String, String> input = Map.of("page", page, "buy", item.buy(), "request", item.request());
            click = callback(plugin, player, current, () -> select.accept(input, index));
        }else{
            click = callback(plugin, player, current, () -> select.accept(Map.of("page", item.page()), index));
        }
        return new Entry(label == null ? item.label() : label, click);
    }

    private ClickEvent callback(JavaPlugin plugin, Player player, int current, Runnable run){
        return ClickEvent.callback(audience -> {
            if (audience == player){
                player.getScheduler().run(plugin, task -> {
                    if (generation == current){
                        generation++;
                        run.run();
                    }
                }, null);
            }
        }, options -> options.uses(1).lifetime(Duration.ofMinutes(5)));
    }

    private static ActionButton button(Entry entry){
        return ActionButton.create(Component.text(entry.label()), null, 160,
                DialogAction.staticAction(entry.click()));
    }
}
