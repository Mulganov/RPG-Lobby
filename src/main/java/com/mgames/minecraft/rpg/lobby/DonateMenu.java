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
    private record Row(String title, Integer price, int icon, boolean selected, ClickEvent click) {}

    private static final Key BOOK = Key.key("bb_store", "merchant_book");
    private static final Key TINY_FONT = Key.key("bb_store", "merchant_tiny");
    private static final Key LABEL_FONT = Key.key("bb_store", "merchant_label");
    private static final Key WIDE_FONT = Key.key("bb_store", "merchant_wide");
    private static final Key TITLE_FONT = Key.key("bb_store", "merchant_title");
    private static final Key PRICE_FONT = Key.key("bb_store", "merchant_price");
    private static final Key BUTTON_FONT = Key.key("bb_store", "merchant_button");
    private static final Key BUTTON_WIDE_FONT = Key.key("bb_store", "merchant_button_wide");
    private static final Key BUTTON_PRICE_FONT = Key.key("bb_store", "merchant_button_price");
    private static final Key COMPACT_PRICE_FONT = Key.key("bb_store", "merchant_compact_price");
    private static final Key COMPACT_ROW_FONT = Key.key("bb_store", "merchant_compact_row");
    private static final Key COMPACT_ROW_TINY_FONT = Key.key("bb_store", "merchant_compact_row_tiny");
    private static final TextColor CREAM = TextColor.color(0xffeacd);
    private static final TextColor DARK = TextColor.color(0x321a0d);
    private static final TextColor MUTED = TextColor.color(0x765c40);
    private static final int[] BOOK_WIDTHS = {480, 400, 308};
    private static final int[] TAB_EDGES = {157, 397, 690, 846, 1032, 1265, 1517};
    private static final int PAGE_SIZE = 3;
    private static final int PLATINUM = 0xf284;
    private static final int PLATINUM_ROW = 0xf285;
    private static final int PLATINUM_COMPACT_ROW = 0xf286;
    private static final int PLATINUM_WIDTH = 16;
    private static final int PLATINUM_SPACE = PLATINUM_WIDTH + 3;
    private static final int BOUNDS = 0xf281;

    private int layout;
    private int generation;

    void show(JavaPlugin plugin, Player player, Page page, String requestedPage, int spread, int guiScale,
              Supplier<Boolean> packLoaded, BiConsumer<Map<String, String>, Integer> select){
        layout = guiScale >= 4 ? 2 : guiScale == 3 ? 1 : 0;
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
        if (page.menu() == null){
            illustrated = false;
        }
        final boolean book = illustrated;
        Menu menu = page.menu();
        List<DialogBody> body = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        boolean topUpShown = book;
        boolean pendingShown = book;
        if (book){
            body.add(DialogBody.plainMessage(draw(plugin, player, page, screen, index, select, current, confirming, layout),
                    BOOK_WIDTHS[layout] + 10));
            for (int i = (TAB_EDGES.length - 1); i < menu.tabs().size(); i++){
                entries.add(entry(plugin, player, menu.tabs().get(i), current, select, 0));
            }
        }else{
            String title = screen.equals("home") ? "Магазин BuildBorn" : page.title();
            body.add(DialogBody.plainMessage(Component.text(title + "  •  " + number(page.platinum()) + " платины")));
            if (confirming && menu != null && menu.selected() != null && menu.quote() != null){
                body.add(DialogBody.plainMessage(Component.text(
                        "Списать " + number(menu.selected().price()) + " платины за «" + menu.selected().label() + "»?")));
                entries.add(entry(plugin, player, menu.quote(), current, select, index, screen, "Подтвердить"));
                entries.add(new Entry("Назад", callback(plugin, player, current,
                        () -> render(plugin, player, page, screen, index, select, false, false))));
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
                                    () -> render(plugin, player, page, screen, index, select, false, false))));
                        }else if (menu == null || menu.selected() != null){
                            entries.add(new Entry(item.label(), callback(plugin, player, current,
                                    () -> render(plugin, player, page, screen, index, select, false, true))));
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
                            () -> render(plugin, player, page, screen, index - 1, select, false, false))));
                }
                if (start + 8 < page.buttons().size()){
                    entries.add(new Entry("Дальше", callback(plugin, player, current,
                            () -> render(plugin, player, page, screen, index + 1, select, false, false))));
                }
            }
        }

        if (!book && page.message() != null){
            body.add(DialogBody.plainMessage(Component.text(page.message(), NamedTextColor.YELLOW), 300));
        }
        if (!book && !page.purchases()){
            body.add(DialogBody.plainMessage(Component.text("Покупки за платину доступны в основном лобби и PROD BuildBorn."), 300));
        }
        if (!confirming && !topUpShown && page.site() != null && page.site().startsWith("https://")){
            entries.add(new Entry("Пополнить платину ↗", ClickEvent.openUrl(page.site() + "/shop#platinum")));
        }
        if (page.pending() != null && !pendingShown){
            boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
            entries.add(new Entry(lobby ? "Где забрать покупку" : "Забрать покупку",
                    callback(plugin, player, current, () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0))));
        }
        if (!confirming && !book){
            entries.add(new Entry("Обновить", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", screen), index))));
        }
        List<ActionButton> actions = new ArrayList<>();
        for (Entry item: entries){
            actions.add(button(item));
        }
        DialogBase base = DialogBase.builder(book ? Component.empty() : Component.text("Магазин BuildBorn"))
                .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).build();
        ActionButton close = button(new Entry("Закрыть", callback(plugin, player, current, player::closeDialog)));
        DialogType type = actions.isEmpty() ? DialogType.notice(close)
                : DialogType.multiAction(actions).columns(2).exitAction(close).build();
        player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(type)));
    }

    private Component draw(JavaPlugin plugin, Player player, Page page, String screen, int index,
                           BiConsumer<Map<String, String>, Integer> select, int current, boolean confirming, int layout){
        Menu menu = page.menu();
        List<Offer> offers = menu.offers();
        List<Button> links = offers.isEmpty() && !"home".equals(screen) ? page.buttons() : List.of();
        int count = Math.max(offers.size(), links.size());
        int last = Math.max(0, (count - 1) / PAGE_SIZE);
        int offset = Math.clamp(index, 0, last);
        int start = offset * PAGE_SIZE;
        boolean wide = layout == 0;
        int width = BOOK_WIDTHS[layout];
        int rows = wide ? 28 : 18;
        int headingRow = wide ? 2 : 1;
        int tabRow = wide ? 5 : 3;
        int firstItemRow = wide ? 10 : 6;
        int rowDistance = wide ? 4 : 3;
        int titleRow = wide ? 17 : 10;
        int buyRow = wide ? 21 : 14;
        int footerRow = wide ? 23 : 15;
        int left = at(width, 174);
        int leftEnd = at(width, 806);
        int right = at(width, 880);
        int rightEnd = at(width, 1510);
        int middle = (right + rightEnd) / 2;
        int buyLeft = at(width, 936);
        int buyRight = at(width, 1455);
        int topUpLeft = at(width, 1241);
        int topUpRight = width - at(width, 161);
        int siteLeft = at(width, 173);
        int siteRight = at(width, 405);
        Key textFont = wide ? WIDE_FONT : LABEL_FONT;
        int step = wide ? 6 : 5;
        Key listFont = layout == 2 ? TINY_FONT : textFont;
        int listStep = layout == 2 ? 4 : step;
        Key rowFont = wide ? WIDE_FONT : layout == 2 ? COMPACT_ROW_TINY_FONT : COMPACT_ROW_FONT;
        int rowPlatinum = wide ? PLATINUM_ROW : PLATINUM_COMPACT_ROW;

        Offer selected = menu.selected();
        boolean paid = menu.paid();
        boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
        Entry pending = page.pending() == null ? null : new Entry(lobby ? "Где забрать" : "Забрать покупку",
                callback(plugin, player, current, () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0)));
        boolean website = page.site() != null && page.site().startsWith("https://");
        Entry site = website ? new Entry("На сайт", ClickEvent.openUrl(page.site() + "/shop")) : null;
        ClickEvent topUp = website ? ClickEvent.openUrl(page.site() + "/shop#platinum") : null;

        Entry purchase = null;
        String productPage = selected == null ? screen : "product/" + selected.key();
        if (paid){
            purchase = pending == null ? new Entry("К товарам", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", menu.active() == null ? "home" : menu.active()), offset))) : pending;
        }else if (selected != null && menu.quote() != null && page.platinum() >= selected.price()){
            purchase = confirming ? entry(plugin, player, menu.quote(), current, select, offset, productPage, "Подтвердить")
                    : new Entry("Купить за " + number(selected.price()), callback(plugin, player, current,
                    () -> render(plugin, player, page, productPage, offset, select, true, true)));
        }

        Entry back = new Entry("Отмена", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset, select, true, false)));
        Entry previous = offset == 0 ? null : new Entry("←", callback(plugin, player, current,
                () -> turn(plugin, player, page, screen, offset - 1, select)));
        Entry next = offset >= last ? null : new Entry("→", callback(plugin, player, current,
                () -> turn(plugin, player, page, screen, offset + 1, select)));

        List<Entry> tabs = new ArrayList<>();
        int active = -1;
        for (int i = 0; i < Math.min(menu.tabs().size(), TAB_EDGES.length - 1); i++){
            Button tab = menu.tabs().get(i);
            tabs.add(entry(plugin, player, tab, current, select, 0, null, tab.label().replace(" ↗", "")));
            if (tab.page() != null && tab.page().equals(menu.active())){
                active = i;
            }
        }
        List<Row> entries = new ArrayList<>();
        for (int i = start; i < count && i < start + PAGE_SIZE; i++){
            if (offers.isEmpty()){
                Entry link = entry(plugin, player, links.get(i), current, select, 0);
                entries.add(new Row(link.label(), null, links.get(i).url() == null ? 7 : 6, false, link.click()));
            }else{
                Offer offer = offers.get(i);
                boolean highlighted = selected != null && selected.key().equals(offer.key());
                ClickEvent pick = callback(plugin, player, current,
                        () -> select.accept(Map.of("page", "product/" + offer.key()), offset));
                entries.add(new Row(offer.label(), offer.price(), productIcon(offer), highlighted, pick));
            }
        }

        TextComponent.Builder view = Component.text().font(BOOK).shadowColor(ShadowColor.none()).color(NamedTextColor.WHITE);
        for (int lineIndex = 0; lineIndex < rows; lineIndex++){
            TextComponent.Builder line = Component.text();
            bitmap(line, BOUNDS, 0, 1);
            bitmap(line, BOUNDS, width - 1, 1);
            if (lineIndex == 0){
                bitmap(line, 0xf200 + layout * 2, 0, width / 2);
                bitmap(line, 0xf201 + layout * 2, width / 2, width / 2);
            }
            if (lineIndex >= headingRow - 1 && lineIndex <= headingRow + 1){
                hit(line, topUpLeft, topUpRight, topUp, "Пополнить платину");
            }
            if (lineIndex == headingRow){
                label(line, "Магазин", at(width, 205), at(width, 550), wide ? TITLE_FONT : WIDE_FONT,
                        wide ? 9 : 6, false, CREAM);
                String balance = number(page.platinum());
                int balanceLeft = at(width, 800);
                int balanceRight = topUpLeft - 7;
                String title = "Платина " + balance;
                if (labelWidth(title, step) + PLATINUM_SPACE > balanceRight - balanceLeft){
                    title = balance;
                }
                currency(line, title, balanceLeft, balanceRight, textFont, step, CREAM, true, PLATINUM_ROW);
                if (topUp != null){
                    bitmap(line, 0xf250 + layout * 2, topUpLeft, topUpRight - topUpLeft);
                    label(line, "Пополнить", topUpLeft + 2, topUpRight - 2, wide ? BUTTON_WIDE_FONT : BUTTON_FONT, step, true, CREAM);
                }
            }
            if (lineIndex >= tabRow - 1 && lineIndex <= tabRow + 1){
                for (int i = 0; i < tabs.size(); i++){
                    int x = at(width, TAB_EDGES[i]);
                    int end = at(width, TAB_EDGES[i+1]) - 2;
                    Entry tab = tabs.get(i);
                    hit(line, x, end, tab.click(), tab.label());
                    if (lineIndex == tabRow){
                        bitmap(line, 0xf210 + layout * 12 + i * 2 + (i == active ? 1 : 0), x, end-x);
                        label(line, tab.label(), x + 1, end - 1, listFont, listStep, true, i == active ? CREAM : DARK);
                    }
                }
            }

            for (int i = 0; i < entries.size(); i++){
                int itemRow = firstItemRow + rowDistance * i;
                Row row = entries.get(i);
                if (lineIndex >= itemRow - 1 && lineIndex <= itemRow + 1 && !confirming && !paid){
                    hit(line, left, leftEnd, row.click(), row.title());
                }
                if (lineIndex == itemRow){
                    bitmap(line, 0xf240 + layout * 2 + (row.selected() ? 1 : 0), left, leftEnd - left);
                    bitmap(line, 0xf260 + row.icon(), left + 4, 23);
                    int separator = at(width, 654);
                    if (row.price() == null){
                        label(line, row.title(), left + 31, leftEnd - 3, rowFont, listStep, false, DARK);
                    }else{
                        String amount = number(row.price());
                        int labelEnd = separator - 7;
                        if (labelWidth(amount, 5) + PLATINUM_SPACE > leftEnd - separator){
                            labelEnd = Math.min(labelEnd, leftEnd - labelWidth(amount, 5) - PLATINUM_SPACE - 10);
                        }
                        label(line, row.title(), left + 31, labelEnd, rowFont, listStep, false, DARK);
                        currency(line, amount, Math.max(labelEnd + 6, left + 32), leftEnd - 5,
                                wide ? LABEL_FONT : COMPACT_PRICE_FONT, 5, DARK, false, rowPlatinum);
                    }
                }
            }

            if (selected != null && !confirming && !paid && lineIndex == (wide ? 9 : 5)){
                int iconSize = wide ? 68 : 40;
                bitmap(line, (wide ? 0xf270 : 0xf278) + productIcon(selected), middle - iconSize / 2, iconSize);
            }
            if (lineIndex == titleRow){
                String title = paid ? "Покупка оплачена" : confirming ? "Подтвердить покупку" : selected != null ? selected.label() : page.title();
                label(line, title == null ? "" : title, right, rightEnd, wide ? PRICE_FONT : LABEL_FONT,
                        wide ? 7 : 5, true, DARK);
            }
            if (confirming && selected != null && lineIndex == titleRow + 1){
                currency(line, "Цена " + number(selected.price()), right, rightEnd, textFont, step, DARK, false, PLATINUM_ROW);
            }
            if (confirming && selected != null && lineIndex == titleRow + 2){
                currency(line, "Остаток " + number(page.platinum() - selected.price()), right, rightEnd,
                        LABEL_FONT, 5, DARK, false, PLATINUM_ROW);
            }
            if (lineIndex >= buyRow - 1 && lineIndex <= buyRow + 1 && purchase != null){
                hit(line, buyLeft, buyRight, purchase.click(), purchase.label());
            }
            if (lineIndex == buyRow){
                if (purchase != null){
                    bitmap(line, 0xf248 + layout, buyLeft, buyRight - buyLeft);
                    if (!confirming && !paid){
                        currency(line, purchase.label(), buyLeft + 3, buyRight - 3, wide ? BUTTON_PRICE_FONT : COMPACT_PRICE_FONT,
                                wide ? 7 : 5, CREAM, false, wide ? PLATINUM : PLATINUM_COMPACT_ROW);
                    }else{
                        label(line, purchase.label(), buyLeft, buyRight, wide ? BUTTON_WIDE_FONT : COMPACT_PRICE_FONT, step, true, CREAM);
                    }
                }else if (selected != null && !paid && !confirming){
                    currency(line, number(selected.price()), buyLeft, buyRight, textFont, step, DARK, false, PLATINUM_ROW);
                }
            }

            if (lineIndex >= footerRow - 1 && lineIndex <= footerRow + 1 && site != null){
                hit(line, siteLeft, siteRight, site.click(), site.label());
            }
            if (lineIndex >= footerRow - 1 && lineIndex <= footerRow + 1 && !confirming && !paid && last > 0){
                int center = (siteRight + leftEnd) / 2;
                boolean drawArrow = lineIndex == footerRow;
                arrow(line, previous, "←", center - 38, drawArrow);
                arrow(line, next, "→", center + 17, drawArrow);
                if (drawArrow){
                    label(line, (offset + 1) + " / " + (last + 1), center - 19, center + 19, LABEL_FONT, 5, true, DARK);
                }
            }
            if (lineIndex == footerRow){
                if (site != null){
                    bitmap(line, 0xf251 + layout * 2, siteLeft, siteRight - siteLeft);
                    label(line, site.label(), siteLeft, siteRight, BUTTON_FONT, 5, true, CREAM);
                }
                if (pending != null && !confirming && !paid){
                    bookControl(line, pending, pending.label(), right, rightEnd);
                }
            }
            if (lineIndex == buyRow + 2 && confirming){
                bookControl(line, back, back.label(), right, rightEnd);
            }
            if (lineIndex == rows - 2){
                String status = page.message();
                if (status == null && !page.purchases()){
                    status = "Покупки доступны в лобби и PROD BuildBorn.";
                }else if (status == null && !confirming && selected != null && menu.quote() != null && page.platinum() < selected.price()){
                    status = "Недостаточно платины";
                }
                label(line, status == null ? "" : status, at(width, 155), at(width, 1500), LABEL_FONT, 5, true, MUTED);
            }
            if (lineIndex > 0){
                view.append(Component.newline());
            }
            // The final advance must also cover every intermediate offset in the line.
            view.append(line).append(move(width + 2));
        }
        return view.build();
    }

    private void turn(JavaPlugin plugin, Player player, Page page, String screen, int index,
                      BiConsumer<Map<String, String>, Integer> select){
        List<Offer> offers = page.menu().offers();
        int start = index * PAGE_SIZE;
        if (start < offers.size()){
            select.accept(Map.of("page", "product/" + offers.get(start).key()), index);
        }else{
            render(plugin, player, page, screen, index, select, true, false);
        }
    }

    private static int at(int width, int artworkX){
        return (artworkX - 98) * width / 1476;
    }

    private static void bookControl(TextComponent.Builder line, Entry action, String label, int left, int right){
        if (action != null){
            hit(line, left, right, action.click(), action.label());
        }
        label(line, label, left, right, LABEL_FONT, 5, true, action == null ? MUTED : DARK);
    }

    private static void arrow(TextComponent.Builder line, Entry action, String label, int x, boolean draw){
        if (action != null){
            hit(line, x, x + 21, action.click(), action.label());
        }
        if (draw){
            bitmap(line, action == null ? 0xf283 : 0xf282, x, 21);
            label(line, label, x, x + 21, LABEL_FONT, 5, true, CREAM);
        }
    }

    private static void hit(TextComponent.Builder line, int left, int right, ClickEvent click, String name){
        if (click != null){
            line.append(move(left)).append(move(right - left).clickEvent(click).hoverEvent(Component.text(name)))
                    .append(move(-right));
        }
    }

    private static void bitmap(TextComponent.Builder line, int glyph, int x, int pixels){
        line.append(move(x)).append(Component.text(Character.toString(glyph))).append(move(-x - pixels - 1));
    }

    private static void currency(TextComponent.Builder line, String value, int left, int right,
                                 Key font, int step, TextColor color, boolean iconFirst, int icon){
        int valueWidth = labelWidth(value, step);
        if (step > 5 && valueWidth + PLATINUM_SPACE > right - left){
            font = font.equals(BUTTON_PRICE_FONT) ? BUTTON_FONT : LABEL_FONT;
            step = 5;
        }
        String text = fitLabel(value, right - left - PLATINUM_SPACE, step);
        valueWidth = labelWidth(text, step);
        int x = left + (right - left - valueWidth - PLATINUM_SPACE) / 2;
        if (iconFirst){
            bitmap(line, icon, x, PLATINUM_WIDTH);
            label(line, text, x + PLATINUM_SPACE, right, font, step, false, color);
        }else{
            label(line, text, x, x + valueWidth, font, step, false, color);
            bitmap(line, icon, x + valueWidth + 3, PLATINUM_WIDTH);
        }
    }

    private static void label(TextComponent.Builder line, String value, int left, int right, Key font, int step, boolean centered,
                              TextColor color){
        if (value.isEmpty()){
            return;
        }
        String text = fitLabel(value, right - left, step);
        int width = labelWidth(text, step);
        int x = centered ? left + (right - left - width) / 2 : left;
        line.append(move(x)).append(Component.text(text, color).font(font)).append(move(-x - width));
    }

    private static String fitLabel(String value, int width, int step){
        if (labelWidth(value, step) <= width){
            return value;
        }
        int end = 0;
        int left = width - 2 * step;
        while (end < value.length() && left >= labelAdvance(value.charAt(end), step)){
            left -= labelAdvance(value.charAt(end++), step);
        }
        return value.substring(0, end).stripTrailing() + "…";
    }

    private static int labelWidth(String label, int step){
        int width = 0;
        for (int i = 0; i < label.length(); i++){
            width += labelAdvance(label.charAt(i), step);
        }
        return width;
    }

    private static int labelAdvance(char ch, int step){
        return switch (ch){
            case '←', '→', '↗', '…' -> step * 2;
            default -> step;
        };
    }

    private static int productIcon(Offer offer){
        String key = offer.key();
        if (key.startsWith("dice_") || key.startsWith("golden_dice_")){
            if (key.endsWith("_t1")){
                return 0;
            }
            if (key.endsWith("_t2")){
                return 1;
            }
            return 2;
        }
        if (key.startsWith("gold_")){
            return 3;
        }
        if (key.startsWith("xp_") || key.startsWith("exp_")){
            return 4;
        }
        return 5;
    }

    private static Component move(int pixels){
        return pixels == 0 ? Component.empty() : Component.text(Character.toString(0xe500 + pixels));
    }

    private static String number(long value){
        return String.format(Locale.US, "%,d", value).replace(',', ' ');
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
