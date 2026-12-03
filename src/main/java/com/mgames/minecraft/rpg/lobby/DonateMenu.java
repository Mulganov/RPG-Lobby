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
    record Menu(List<Button> tabs, String active, List<Offer> offers, Offer selected, Button quote, boolean paid, int version) {}
    record Page(String title, String site, long platinum, String message, boolean purchases, Order pending,
                List<Button> buttons, String page, Menu menu) {}

    private record Entry(String label, ClickEvent click) {}
    private record Cell(String label, String price, ClickEvent click, int style, int width) {}

    private static final Key FONT = Key.key("bb_store", "storefront");
    private static final TextColor INK = TextColor.color(0x29291f);
    private static final int CHAR_WIDTH = 6;
    private static final int LEFT = 188;
    private static final int RIGHT = 212;
    private static final int PANEL_WIDTH = LEFT + RIGHT;
    private static final int WIDTH = PANEL_WIDTH + 9;
    private static final int[] TAB_WIDTHS = {52, 86, 36, 48, 80, 98};
    private static final int[] TILE_WIDTHS = {PANEL_WIDTH, LEFT, RIGHT, 52, 86, 36, 48, 80, 98, 94, 132, 140, 128};
    private static final int LIST_SIZE = 3;
    private static final int HEADER = 0;
    private static final int SURFACE = 1;
    private static final int BUTTON = 2;
    private static final int SELECTED = 3;
    private static final int GOLD = 4;
    private static final int OFFER = 5;
    private static final int OFFER_SELECTED = 6;
    private static final int DETAIL = 7;
    private static final int FOOTER = 8;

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
        if (ready == null && checksLeft > 0){
            player.getScheduler().runDelayed(plugin, task -> {
                showWhenReady(plugin, player, page, screen, index, packLoaded, select, current, checksLeft - 1);
            }, null, 10L);
            return;
        }

        if (!Boolean.TRUE.equals(ready)){
            plugin.getLogger().info("Обычный интерфейс /donate для " + player.getName()
                    + (ready == null ? ": ожидается подтверждение ресурспака" : ": ресурспак не загружен"));
        }
        render(plugin, player, page, screen, index, select, Boolean.TRUE.equals(ready), false);
    }

    private void render(JavaPlugin plugin, Player player, Page page, String screen, int index,
                        BiConsumer<Map<String, String>, Integer> select, boolean illustrated, boolean confirming){
        int current = ++generation;
        Menu menu = page.menu();
        List<DialogBody> body = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        boolean topUpShown = illustrated && menu != null;
        boolean pendingShown = topUpShown;
        if (menu != null && illustrated){
            body.add(DialogBody.plainMessage(draw(plugin, player, page, screen, index, select, current, confirming), WIDTH));
            for (int i = 6; i < menu.tabs().size(); i++){
                entries.add(entry(plugin, player, menu.tabs().get(i), current, select, 0));
            }
        }else{
            String title = screen.equals("home") ? "Магазин BuildBorn" : page.title();
            if (!illustrated){
                body.add(DialogBody.plainMessage(Component.text(title + "  •  " + number(page.platinum()) + " пл.")));
            }
            if (confirming && menu != null && menu.selected() != null && menu.quote() != null){
                body.add(DialogBody.plainMessage(Component.text(
                        "Списать " + number(menu.selected().price()) + " пл. за «" + menu.selected().label() + "»?")));
                entries.add(entry(plugin, player, menu.quote(), current, select, index, screen, "Подтвердить"));
                entries.add(new Entry("Назад", callback(plugin, player, current,
                        () -> render(plugin, player, page, screen, index, select, illustrated, false))));
            }else{
                int start = Math.clamp(index, 0, Math.max(0, (page.buttons().size() - 1) / 8)) * 8;
                for (Button item: page.buttons().subList(start, Math.min(start + 8, page.buttons().size()))){
                    if (item.buy() != null){
                        if (menu != null && (menu.paid() || menu.quote() == null)){
                            continue;
                        }
                        if (menu == null && confirming){
                            entries.add(entry(plugin, player, item, current, select, index, screen, "Подтвердить · " + item.label()));
                            entries.add(new Entry("Отмена", callback(plugin, player, current,
                                    () -> render(plugin, player, page, screen, index, select, illustrated, false))));
                        }else if (menu == null || menu.selected() != null){
                            entries.add(new Entry(item.label(), callback(plugin, player, current,
                                    () -> render(plugin, player, page, screen, index, select, illustrated, true))));
                        }else{
                            entries.add(entry(plugin, player, item, current, select, index, screen, null));
                        }
                    }else{
                        entries.add(entry(plugin, player, item, current, select, 0));
                        topUpShown |= page.site() != null && (page.site() + "/shop#platinum").equals(item.url());
                        pendingShown |= "claim".equals(item.page()) || "delivery".equals(item.page());
                    }
                }
                if (start > 0){
                    entries.add(new Entry("Назад", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, index - 1, select, illustrated, false))));
                }
                if (start + 8 < page.buttons().size()){
                    entries.add(new Entry("Дальше", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, index + 1, select, illustrated, false))));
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
            entries.add(new Entry("Пополнить платину ↗", ClickEvent.openUrl(page.site() + "/shop#platinum")));
        }
        if (page.pending() != null && !pendingShown){
            boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
            entries.add(new Entry(lobby ? "Где забрать покупку" : "Забрать покупку",
                    callback(plugin, player, current, () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0))));
        }
        if (!confirming && (!illustrated || menu == null)){
            entries.add(new Entry("Обновить", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", screen), index))));
        }
        List<ActionButton> actions = new ArrayList<>();
        if (illustrated && menu == null){
            if (!"home".equals(screen)){
                body.add(0, DialogBody.plainMessage(Component.text(page.title()), WIDTH));
            }
            body.add(0, DialogBody.plainMessage(drawButtons(page, screen, entries), WIDTH));
        }else{
            for (Entry item: entries){
                actions.add(button(item));
            }
        }
        DialogBase base = DialogBase.builder(Component.text(illustrated ? "BuildBorn" : "Магазин BuildBorn"))
                .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).build();
        ActionButton close = button(new Entry("Закрыть", callback(plugin, player, current, player::closeDialog)));
        player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(actions.isEmpty()
                ? DialogType.notice(close) : DialogType.multiAction(actions).columns(2).exitAction(close).build())));
    }

    private Component drawButtons(Page page, String screen, List<Entry> entries){
        TextComponent.Builder view = Component.text().font(FONT).shadowColor(ShadowColor.none());
        for (int slice = 0; slice < 3; slice++){
            if (slice > 0){
                view.append(Component.newline());
            }
            header(view, page, slice);
            view.append(shift(1));
        }
        for (int i = 0; i < entries.size(); i += 2){
            Entry right = i + 1 < entries.size() ? entries.get(i + 1) : null;
            for (int slice = 0; slice < 3; slice++){
                view.append(Component.newline());
                append(view, cell(entries.get(i), BUTTON, LEFT, slice), slice);
                append(view, cell(right, BUTTON, RIGHT, slice), slice);
                view.append(shift(1));
            }
        }
        return view.build();
    }

    private Component draw(JavaPlugin plugin, Player player, Page page, String screen, int index,
                           BiConsumer<Map<String, String>, Integer> select, int current, boolean confirming){
        Menu menu = page.menu();
        Offer selected = menu.selected();
        List<Offer> offers = menu.offers();
        int maxIndex = Math.max(0, (offers.size() - 1) / LIST_SIZE);
        int offset = Math.clamp(index, 0, maxIndex);
        int start = offset * LIST_SIZE;
        List<Button> links = offers.isEmpty() && !screen.equals("home") ? page.buttons() : List.of();
        String title = selected == null ? "" : selected.label();
        int titleBreak = Math.min(title.length(), (RIGHT - 12) / CHAR_WIDTH);
        if (titleBreak < title.length()){
            int space = title.lastIndexOf(' ', titleBreak);
            if (space >= titleBreak / 2){
                titleBreak = space;
            }
        }
        String titleFirst = title.substring(0, titleBreak);
        String titleSecond = title.substring(titleBreak).strip();
        String productPage = selected == null ? screen : "product/" + selected.key();
        boolean canBuy = selected != null && menu.quote() != null && page.platinum() >= selected.price();
        Entry purchase = null;

        if (menu.paid()){
            boolean pending = page.pending() != null;
            boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
            String destination = pending ? (lobby ? "delivery" : "claim") : menu.active();
            String label = pending ? (lobby ? "Где забрать" : "Забрать покупку") : "К товарам";
            purchase = new Entry(label, callback(plugin, player, current,
                    () -> select.accept(Map.of("page", destination), 0)));
        }else if (canBuy){
            purchase = confirming ? entry(plugin, player, menu.quote(), current, select, offset, productPage, "Подтвердить")
                    : new Entry("Купить за " + number(selected.price()) + " пл.", callback(plugin, player, current,
                    () -> render(plugin, player, page, productPage, offset, select, true, true)));
        }

        Entry previous = offset == 0 ? null : new Entry("← Назад", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset - 1, select, true, false)));
        Entry next = offset >= maxIndex ? null : new Entry("Дальше →", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset + 1, select, true, false)));
        Entry back = new Entry("Назад", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset, select, true, false)));
        Entry refresh = new Entry("Обновить", callback(plugin, player, current,
                () -> select.accept(Map.of("page", screen), offset)));
        Entry topUp = page.site() != null && page.site().startsWith("https://")
                ? new Entry("Пополнить платину ↗", ClickEvent.openUrl(page.site() + "/shop#platinum")) : null;
        Entry pending = null;
        if (page.pending() != null && !menu.paid()){
            boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
            pending = new Entry(lobby ? "Где забрать" : "Забрать покупку", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0)));
        }else if (page.site() != null && page.site().startsWith("https://")){
            pending = new Entry("На сайт ↗", ClickEvent.openUrl(page.site() + "/shop"));
        }

        TextComponent.Builder view = Component.text().font(FONT).shadowColor(ShadowColor.none());
        for (int row = 0; row < 24; row++){
            if (row > 0){
                view.append(Component.newline());
            }
            int slice = row % 3;
            if (row < 3){
                header(view, page, slice);
            }else if (row < 6){
                for (int i = 0; i < TAB_WIDTHS.length; i++){
                    Button tab = i < menu.tabs().size() ? menu.tabs().get(i) : null;
                    Entry tabEntry = tab == null ? null : entry(plugin, player, tab, current, select, 0);
                    int style = tab == null ? SURFACE : java.util.Objects.equals(tab.page(), menu.active()) ? SELECTED : BUTTON;
                    append(view, cell(tabEntry, style, TAB_WIDTHS[i], slice), slice);
                }
            }else if (row < 18){
                int slot = (row - 6) / 4;
                int line = (row - 6) % 4;
                if (line < 3 && start + slot < offers.size()){
                    Offer offer = offers.get(start + slot);
                    ClickEvent pick = callback(plugin, player, current,
                            () -> select.accept(Map.of("page", "product/" + offer.key()), offset));
                    String price = number(offer.price()) + " пл.";
                    boolean active = selected != null && selected.key().equals(offer.key());
                    boolean fitsPriceColumn = LEFT - 9 - price.length() * CHAR_WIDTH >= 124;
                    int style = fitsPriceColumn ? (active ? OFFER_SELECTED : OFFER) : (active ? SELECTED : BUTTON);
                    append(view, new Cell(line == 1 ? offer.label() : "", line == 1 ? price : "",
                            pick, style, LEFT), line);
                    int icon = 0xf020 + iconKind(offer) * 3 + line;
                    view.append(shift(7 - LEFT)).append(Component.text(Character.toString(icon)).clickEvent(pick))
                            .append(shift(LEFT - 7 - 18));
                }else if (line < 3 && slot < links.size()){
                    append(view, cell(entry(plugin, player, links.get(slot), current, select, 0), BUTTON, LEFT, line), line);
                }else{
                    append(view, new Cell("", "", null, SURFACE, LEFT), slice);
                }

                String detail = "";
                if (selected != null && !confirming && !menu.paid() && row >= 6 && row < 11){
                    detail = icon(selected, row - 6);
                }else if (row == 11){
                    detail = menu.paid() ? "Покупка оплачена" : confirming ? "Подтвердить покупку"
                            : selected == null ? (links.isEmpty() ? "Выбери товар" : page.title()) : titleFirst;
                }else if (row == 12 && selected != null && !confirming && !menu.paid()){
                    detail = titleSecond;
                }else if (row == 13 && (confirming || menu.paid())){
                    detail = titleFirst;
                }else if (row == 14 && (confirming || menu.paid())){
                    detail = titleSecond;
                }else if (row == 15 && confirming && selected != null){
                    detail = "Цена · " + number(selected.price()) + " пл.";
                }else if (row == 17 && confirming && selected != null){
                    detail = "Остаток · " + number(page.platinum() - selected.price()) + " пл.";
                }else if (row == 15 && selected != null && !menu.paid() && menu.quote() == null){
                    detail = "Цена · " + number(selected.price()) + " пл.";
                }else if (row == 17 && selected != null && !menu.paid() && !confirming && menu.quote() != null && !canBuy){
                    detail = "Недостаточно платины";
                }
                append(view, new Cell(detail, "", null, DETAIL, RIGHT), slice);
            }else if (row < 21){
                append(view, cell(confirming ? back : previous, BUTTON, LEFT / 2, slice), slice);
                append(view, cell(confirming ? null : next, BUTTON, LEFT / 2, slice), slice);
                append(view, cell(purchase, confirming ? SELECTED : GOLD, RIGHT, slice), slice);
            }else{
                append(view, cell(refresh, FOOTER, 132, slice), slice);
                append(view, cell(topUp, FOOTER, 140, slice), slice);
                append(view, cell(pending, FOOTER, 128, slice), slice);
            }

            // The widget measures its height at the final line width. Keep that width
            // at least as large as the furthest point reached before any reverse shift.
            view.append(shift(1));
        }
        return view.build();
    }

    private static void header(TextComponent.Builder view, Page page, int slice){
        append(view, new Cell(slice == 1 ? "Магазин BuildBorn" : "", "", null, HEADER, LEFT), slice);
        String balance = slice == 1 ? number(page.platinum()) + " пл." : "";
        append(view, new Cell("", balance, null, HEADER, RIGHT), slice);
    }

    private static Cell cell(Entry entry, int style, int width, int slice){
        return new Cell(entry != null && slice == 1 ? entry.label() : "", "",
                entry == null ? null : entry.click(), entry == null && style != FOOTER ? SURFACE : style, width);
    }

    private static void append(TextComponent.Builder view, Cell cell, int slice){
        int width = cell.width();
        int tile = 0xe000 + widthIndex(width) * 27 + cell.style() * 3 + slice;
        String price = cell.price();
        boolean offer = width == LEFT && !price.isEmpty();
        int priceX = width - 9 - price.length() * CHAR_WIDTH;
        int maxLabel = price.isEmpty() ? width - 12 : (offer ? Math.min(96, priceX - 30) : priceX - 15);
        String label = fit(cell.label(), maxLabel);
        boolean icon = label.length() == 1 && label.charAt(0) >= 0xf000 && label.charAt(0) < 0xf014;
        int textWidth = icon ? 46 : textWidth(label);
        int start = cell.style() == HEADER && width == LEFT ? 9 : price.isEmpty() ? (width - textWidth) / 2 : offer ? 27 : 12;
        Component part = Component.text(Character.toString(tile)).append(shift(-(width + 1)))
                .append(shift(start)).append(Component.text(label, icon ? NamedTextColor.WHITE : INK));
        int used = start + textWidth;
        if (!price.isEmpty()){
            part = part.append(shift(priceX - used)).append(Component.text(price, INK));
            used = priceX + price.length() * CHAR_WIDTH;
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

    private static int widthIndex(int width){
        for (int i = 0; i < TILE_WIDTHS.length; i++){
            if (TILE_WIDTHS[i] == width){
                return i;
            }
        }
        throw new IllegalArgumentException("Unsupported shop tile width: " + width);
    }

    private static String icon(Offer offer, int slice){
        return Character.toString(0xf000 + iconKind(offer) * 5 + slice);
    }

    private static int iconKind(Offer offer){
        String key = offer.key();
        return key.startsWith("gold_") ? 0 : key.startsWith("dice_") ? 1 : key.startsWith("xp_") ? 2 : 3;
    }

    private static String fit(String text, int limit){
        if (textWidth(text) <= limit){
            return text;
        }
        int end = 0;
        int remaining = limit - 2 * CHAR_WIDTH;
        while (end < text.length() && remaining >= glyphWidth(text.charAt(end))){
            remaining -= glyphWidth(text.charAt(end++));
        }
        return text.substring(0, end) + "…";
    }

    private static int textWidth(String text){
        int width = 0;
        for (int i = 0; i < text.length(); i++){
            width += glyphWidth(text.charAt(i));
        }
        return width;
    }

    private static int glyphWidth(char ch){
        return switch (ch){
            case '←', '→', '↗', '…' -> 2 * CHAR_WIDTH;
            default -> CHAR_WIDTH;
        };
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
