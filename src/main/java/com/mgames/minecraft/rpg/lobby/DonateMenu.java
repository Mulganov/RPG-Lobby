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
    private record Card(String title, Integer price, int icon, boolean selected, ClickEvent select, ClickEvent action) {}

    private static final Key COUNTER = Key.key("bb_store", "counter");
    private static final Key LABEL_FONT = Key.key("bb_store", "counter_label");
    private static final Key WIDE_FONT = Key.key("bb_store", "counter_wide");
    private static final Key TITLE_FONT = Key.key("bb_store", "counter_title");
    private static final Key PRICE_FONT = Key.key("bb_store", "counter_price");
    private static final TextColor CREAM = TextColor.color(0xffeacd);
    private static final TextColor DARK = TextColor.color(0x321a0d);
    private static final TextColor MUTED = TextColor.color(0xc4a691);
    private static final int[] COUNTER_WIDTHS = {480, 400, 308};
    private static final int[] TAB_WEIGHTS = {15, 23, 10, 12, 18, 22};
    private static final int PAGE_SIZE = 3;
    private static final int PLATINUM = 0xf158;

    private int layout;
    private boolean compact;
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
        final boolean counter = illustrated;
        Menu menu = page.menu();
        List<DialogBody> body = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        boolean topUpShown = counter;
        boolean pendingShown = counter;
        int screenLayout = compact ? 2 : layout;
        if (counter){
            body.add(DialogBody.plainMessage(draw(plugin, player, page, screen, index, select, current, confirming, screenLayout),
                    COUNTER_WIDTHS[screenLayout] + 10));
            for (int i = TAB_WEIGHTS.length; i < menu.tabs().size(); i++){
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

        if (!counter && page.message() != null){
            body.add(DialogBody.plainMessage(Component.text(page.message(), NamedTextColor.YELLOW), 300));
        }
        if (!counter && !page.purchases()){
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
        if (!confirming && !counter){
            entries.add(new Entry("Обновить", callback(plugin, player, current,
                    () -> select.accept(Map.of("page", screen), index))));
        }
        List<ActionButton> actions = new ArrayList<>();
        for (Entry item: entries){
            actions.add(button(item));
        }
        DialogBase base = DialogBase.builder(counter ? Component.empty() : Component.text("Магазин BuildBorn"))
                .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).body(body).build();
        ActionButton close = button(new Entry("Закрыть", callback(plugin, player, current, player::closeDialog)));
        DialogType type;
        if (counter && actions.isEmpty() && layout != 2){
            Entry fit = new Entry(compact ? "Шире" : "Уместить", callback(plugin, player, current, () -> {
                compact = !compact;
                render(plugin, player, page, screen, index, select, true, confirming);
            }));
            type = DialogType.confirmation(button(fit), close);
        }else{
            type = actions.isEmpty() ? DialogType.notice(close)
                    : DialogType.multiAction(actions).columns(2).exitAction(close).build();
        }
        player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(type)));
    }

    private Component draw(JavaPlugin plugin, Player player, Page page, String screen, int index,
                           BiConsumer<Map<String, String>, Integer> select, int current, boolean confirming, int layout){
        Menu menu = page.menu();
        Offer selected = menu.selected();
        List<Offer> offers = menu.offers();
        List<Button> links = offers.isEmpty() && !screen.equals("home") ? page.buttons() : List.of();
        int count = Math.max(offers.size(), links.size());
        int last = Math.max(0, (count - 1) / PAGE_SIZE);
        int offset = Math.clamp(index, 0, last);
        int width = COUNTER_WIDTHS[layout];
        boolean wide = layout == 0;
        int rows = wide ? 26 : 18;
        int titleRow = wide ? 16 : 11;
        int priceRow = wide ? 19 : 13;
        int footerRow = wide ? 23 : 16;
        Key productFont = layout == 2 ? LABEL_FONT : WIDE_FONT;
        int productStep = layout == 2 ? 5 : 6;
        int start = offset * PAGE_SIZE;
        boolean paid = menu.paid();
        boolean details = confirming || paid || count == 0;
        boolean lobby = "RPG-Lobby".equalsIgnoreCase(plugin.getName());
        ClickEvent site = page.site() != null && page.site().startsWith("https://")
                ? ClickEvent.openUrl(page.site() + "/shop") : null;
        ClickEvent topUp = site == null ? null : ClickEvent.openUrl(page.site() + "/shop#platinum");
        Entry pending = page.pending() == null ? null : new Entry(lobby ? "Где забрать" : "Забрать покупку",
                callback(plugin, player, current, () -> select.accept(Map.of("page", lobby ? "delivery" : "claim"), 0)));
        Entry refresh = new Entry("Обновить", callback(plugin, player, current,
                () -> select.accept(Map.of("page", screen), offset)));
        Entry previous = offset == 0 ? null : new Entry("←", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset - 1, select, true, false)));
        Entry next = offset >= last ? null : new Entry("→", callback(plugin, player, current,
                () -> render(plugin, player, page, screen, offset + 1, select, true, false)));
        Entry back = new Entry(confirming ? "Отмена" : "К товарам", callback(plugin, player, current, () -> {
            if (confirming){
                render(plugin, player, page, screen, offset, select, true, false);
            }else{
                select.accept(Map.of("page", menu.active() == null ? "home" : menu.active()), offset);
            }
        }));
        Entry purchase = null;
        if (confirming && selected != null && menu.quote() != null && page.platinum() >= selected.price()){
            purchase = entry(plugin, player, menu.quote(), current, select, offset, "product/" + selected.key(), "Подтвердить");
        }

        List<Entry> tabs = new ArrayList<>();
        int activeTab = -1;
        for (int i = 0; i < Math.min(menu.tabs().size(), TAB_WEIGHTS.length); i++){
            Button tab = menu.tabs().get(i);
            tabs.add(entry(plugin, player, tab, current, select, 0, null, tab.label().replace(" ↗", "")));
            if (tab.page() != null && tab.page().equals(menu.active())){
                activeTab = i;
            }
        }

        List<Card> cards = new ArrayList<>();
        for (int slot = 0; !details && start + slot < count && slot < PAGE_SIZE; slot++){
            if (!offers.isEmpty()){
                Offer offer = offers.get(start + slot);
                String product = "product/" + offer.key();
                boolean active = selected != null && selected.key().equals(offer.key());
                ClickEvent pick = callback(plugin, player, current, () -> select.accept(Map.of("page", product), offset));
                ClickEvent price = pick;
                if (active){
                    price = null;
                    if (menu.quote() != null && page.platinum() >= offer.price()){
                        price = callback(plugin, player, current,
                                () -> render(plugin, player, page, product, offset, select, true, true));
                    }
                }
                cards.add(new Card(offer.label(), offer.price(), productIcon(offer), active, pick, price));
            }else{
                Button link = links.get(start + slot);
                Entry action = entry(plugin, player, link, current, select, 0);
                int icon = link.url() == null ? 7 : 6;
                cards.add(new Card(action.label(), null, icon, false, action.click(), action.click()));
            }
        }

        TextComponent.Builder view = Component.text().font(COUNTER).shadowColor(ShadowColor.none()).color(NamedTextColor.WHITE);
        for (int row = 0; row < rows; row++){
            TextComponent.Builder line = Component.text();
            bitmap(line, 0xf15c, 0, 1);
            bitmap(line, 0xf15c, width - 1, 1);
            if (row == 0){
                int frame = 0xf100 + layout * 2;
                bitmap(line, frame, 0, width / 2);
                bitmap(line, frame + 1, width / 2, width / 2);
            }
            if (row == 1 || row == 2){
                hit(line, width - 98, width - 10, topUp, "Пополнить платину");
            }
            if (row == 1){
                label(line, "Магазин", 12, 103, TITLE_FONT, 8, false, CREAM);
                currency(line, "Платина " + number(page.platinum()), 118, width - 105, LABEL_FONT, 5, CREAM);
                label(line, "Пополнить", width - 98, width - 10, LABEL_FONT, 5, true, topUp == null ? MUTED : CREAM);
            }
            if (row == 3 || row == 4){
                for (int i = 0; i < tabs.size(); i++){
                    int left = tabEdge(width, i);
                    int right = tabEdge(width, i + 1);
                    Entry tab = tabs.get(i);
                    hit(line, left, right, tab.click(), tab.label());
                    if (row == 3){
                        if (i == activeTab){
                            bitmap(line, 0xf110 + layout * 6 + i, left, right - left);
                        }
                        label(line, tab.label(), left, right, productFont, productStep, true, i == activeTab ? DARK : CREAM);
                    }
                }
            }
            if (row >= 5 && row <= priceRow + 1){
                for (int i = 0; i < cards.size(); i++){
                    Card card = cards.get(i);
                    int left = 10 + (width - 20) * i / 3;
                    int right = 10 + (width - 20) * (i + 1) / 3 - (i == 2 ? 0 : 6);
                    int middle = (left + right) / 2;
                    ClickEvent action = row >= priceRow ? card.action() : card.select();
                    String hover = row >= priceRow && card.price() != null ? "Цена · " + number(card.price()) + " платины" : card.title();
                    hit(line, left, right, action, hover);
                    if (row == 5){
                        int tile = 0xf130 + layout * 6 + i * 2 + (card.selected() ? 1 : 0);
                        bitmap(line, tile, left, right - left);
                        if (!wide){
                            bitmap(line, 0xf150 + card.icon(), middle - 27, 54);
                        }
                    }else if (wide && row == 6){
                        bitmap(line, 0xf160 + card.icon(), middle - 42, 84);
                    }else if (row == titleRow || row == titleRow + 1){
                        String[] title = wrapTitle(card.title(), (right - left - 10) / productStep);
                        label(line, title[row - titleRow], left + 4, right - 4, productFont, productStep, true, CREAM);
                    }else if (row == priceRow){
                        TextColor color = card.action() == null ? MUTED : CREAM;
                        if (card.price() != null){
                            currency(line, number(card.price()), left + 4, right - 4, PRICE_FONT, 7, color);
                        }else{
                            label(line, card.icon() == 6 ? "На сайт" : "Открыть", left, right, LABEL_FONT, 5, true, color);
                        }
                    }
                }
            }
            if (details){
                int headingRow = wide ? 10 : 7;
                if (row == headingRow){
                    String heading = confirming ? "Подтвердить покупку" : paid ? "Покупка оплачена" : page.title();
                    label(line, heading, 12, width - 12, PRICE_FONT, 7, true, CREAM);
                }else if (row == headingRow + 2 && selected != null){
                    label(line, selected.label(), 12, width - 12, LABEL_FONT, 5, true, CREAM);
                }else if (row == headingRow + 3 && confirming && selected != null){
                    currency(line, "Цена  " + number(selected.price()), 12, width - 12, PRICE_FONT, 7, CREAM);
                }else if (row == headingRow + 4 && confirming && selected != null){
                    currency(line, "Остаток  " + number(page.platinum() - selected.price()), 12, width - 12, LABEL_FONT, 5, MUTED);
                }else if (row == headingRow + 5){
                    int middle = width / 2;
                    hit(line, middle - 117, middle - 8, back.click(), back.label());
                    bitmap(line, 0xf159, middle - 117, 109);
                    label(line, back.label(), middle - 117, middle - 8, LABEL_FONT, 5, true, CREAM);
                    Entry action = confirming ? purchase : pending;
                    if (action != null){
                        hit(line, middle + 8, middle + 117, action.click(), action.label());
                        bitmap(line, 0xf15a, middle + 8, 109);
                        label(line, action.label(), middle + 8, middle + 117, LABEL_FONT, 5, true, CREAM);
                    }
                }
            }
            if (row == footerRow - 1 || row == footerRow){
                if (site != null){
                    footer(line, new Entry("На сайт", site), 10, 70, row == footerRow);
                }
                if (!details && last > 0){
                    int middle = width / 2;
                    footer(line, previous, middle - 51, middle - 24, row == footerRow);
                    footer(line, next, middle + 24, middle + 51, row == footerRow);
                    if (row == footerRow){
                        bitmap(line, 0xf15b, middle - 51, 27);
                        bitmap(line, 0xf15b, middle + 24, 27);
                        label(line, "←", middle - 51, middle - 24, LABEL_FONT, 5, true, previous == null ? MUTED : CREAM);
                        label(line, "→", middle + 24, middle + 51, LABEL_FONT, 5, true, next == null ? MUTED : CREAM);
                        label(line, (offset + 1) + " / " + (last + 1), middle - 24, middle + 24, LABEL_FONT, 5, true, CREAM);
                    }
                }
                if (pending != null && !details){
                    footer(line, pending, width - 111, width - 10, row == footerRow);
                }else if (!details){
                    footer(line, refresh, width - 81, width - 10, row == footerRow);
                }
            }
            if (row == rows - 1){
                String status = page.message();
                if (status == null && !page.purchases()){
                    status = "Покупки доступны в лобби и PROD BuildBorn.";
                }else if (status == null && !details && selected != null && menu.quote() != null && page.platinum() < selected.price()){
                    status = "Недостаточно платины";
                }
                label(line, status == null ? "" : status, 10, width - 10, LABEL_FONT, 5, true, MUTED);
            }

            if (row > 0){
                view.append(Component.newline());
            }
            // Keep the measured width beyond every intermediate drawing position.
            view.append(line).append(move(width + 2));
        }
        return view.build();
    }

    private static void footer(TextComponent.Builder line, Entry entry, int left, int right, boolean textRow){
        if (entry == null){
            return;
        }
        if (textRow && !entry.label().equals("←") && !entry.label().equals("→")){
            control(line, entry, left, right);
        }else{
            hit(line, left, right, entry.click(), entry.label());
        }
    }

    private static void control(TextComponent.Builder line, Entry entry, int left, int right){
        if (entry != null){
            hit(line, left, right, entry.click(), entry.label());
            label(line, entry.label(), left, right, LABEL_FONT, 5, true, CREAM);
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

    private static void currency(TextComponent.Builder line, String value, int left, int right, Key font, int step, TextColor color){
        if (labelWidth(value, step) + 14 > right - left){
            font = LABEL_FONT;
            step = 5;
        }
        int x = left + (right - left - labelWidth(value, step) - 14) / 2;
        bitmap(line, PLATINUM, x, 11);
        label(line, value, x + 14, right, font, step, false, color);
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

    private static String[] wrapTitle(String title, int columns){
        if (title.length() <= columns){
            return new String[]{title, ""};
        }
        int cut = title.lastIndexOf(' ', columns);
        if (cut < columns / 2){
            cut = columns;
        }
        return new String[]{title.substring(0, cut), title.substring(cut).stripLeading()};
    }

    private static int tabEdge(int width, int index){
        int weight = 0;
        for (int i = 0; i < index; i++){
            weight += TAB_WEIGHTS[i];
        }
        return 10 + (width - 20) * weight / 100;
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
