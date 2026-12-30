package com.mgames.minecraft.rpg.lobby;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import io.papermc.paper.connection.PlayerConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.event.ClickCallback;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.util.CachedServerIcon;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.sign.Side;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.NPC;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class LobbyPlugin extends JavaPlugin implements Listener {

    private static final NamespacedKey SESSION_COOKIE = new NamespacedKey("rpg_lobby", "session");
    private static final NamespacedKey TICKET_COOKIE = new NamespacedKey("rpg_lobby", "ticket");
    private static final NamespacedKey LEGACY_TRUSTED_LOGIN = new NamespacedKey("rpg_lobby", "trusted_login");
    private static final NamespacedKey MODES_SELECTOR = new NamespacedKey("rpg_lobby", "modes_selector");
    private static final int PLATFORM_RADIUS = 16;
    private static final int SPAWN_Y = 65;
    private static final int MAX_MENU_SIZE = 54;
    private static final int PAGE_SIZE = 45;
    // Маяк ждёт до 60 с остановку и до 300 с готовность. Ещё 30 с на опросы.
    private static final int START_TIMEOUT_SECONDS = 390;
    private static final NamespacedKey GUI_SCALE = new NamespacedKey("rpg_lobby", "gui_scale");

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final long startedAt = System.currentTimeMillis();
    private LobbyApi api;
    private World lobbyWorld;
    private volatile int productionPlayers;
    private volatile String lobbyMotd;
    private LobbyIcon lobbyIcon;

    @Override
    public void onEnable(){
        try{
            api = new LobbyApi();
        }catch (IllegalArgumentException exception){
            getLogger().severe(exception.getMessage());
            Bukkit.shutdown();
            return;
        }
        try{
            Path file = getDataFolder().toPath().resolve("motd.txt");
            if (Files.exists(file)){
                lobbyMotd = Files.readString(file);
            }
        }catch (IOException exception){
            getLogger().warning("Не удалось прочитать имя лобби: " + exception.getMessage());
        }

        lobbyIcon = new LobbyIcon(this);
        lobbyIcon.load();
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::reportAnalytics, 1L, 20L * 15);
    }

    @EventHandler
    public void onPing(PaperServerListPingEvent event){
        CachedServerIcon icon = lobbyIcon.current();
        if (icon != null){
            event.setServerIcon(icon);
        }
        String motd = lobbyMotd;
        if (motd != null){
            event.motd(Component.text(motd));
        }
        event.setNumPlayers(event.getNumPlayers() + productionPlayers);
    }

    private void reportAnalytics(){
        List<Map<String, Object>> players = new ArrayList<>();
        for (Player player: Bukkit.getOnlinePlayers()){
            Session session = sessions.get(player.getUniqueId());
            if (session != null){
                players.add(Map.of("sessionId", session.analyticsId, "joinedAt", session.joinedAt,
                        "uuid", player.getUniqueId().toString(), "name", player.getName()));
            }
        }

        api.snapshot(Map.of("mode", "lobby", "serverName", "Лобби", "startedAt", startedAt,
                "capturedAt", System.currentTimeMillis(), "maxPlayers", Bukkit.getMaxPlayers(),
                "minecraftVersion", Bukkit.getMinecraftVersion(), "pluginVersion", getPluginMeta().getVersion(),
                "players", players)).thenAccept(count -> productionPlayers = Math.max(0, count)).exceptionally(failure -> {
            productionPlayers = 0;
            getLogger().warning("Не удалось отправить аналитику лобби: " + failure.getMessage());
            return null;
        });
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id){
        return new ChunkGenerator() {
        };
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event){
        World world = Bukkit.getWorlds().getFirst();
        lobbyWorld = world;
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.SPAWN_PHANTOMS, false);
        world.setGameRule(GameRules.SPAWN_PATROLS, false);
        world.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        removeMobs(world.getEntitiesByClass(Mob.class));

        for (int x = -PLATFORM_RADIUS; x <= PLATFORM_RADIUS; x++){
            for (int z = -PLATFORM_RADIUS; z <= PLATFORM_RADIUS; z++){
                Material block = Math.max(Math.abs(x), Math.abs(z)) == PLATFORM_RADIUS ? Material.SEA_LANTERN : Material.SMOOTH_STONE;
                Block floor = world.getBlockAt(x, SPAWN_Y - 1, z);
                if (floor.getType() != block){
                    floor.setType(block, false);
                }
            }
        }
        for (BlockFace side: List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST)){
            Block block = world.getBlockAt(side.getModX() * 5, SPAWN_Y, side.getModZ() * 5);
            block.setType(Material.OAK_SIGN, false);
            Rotatable rotation = (Rotatable) block.getBlockData();
            rotation.setRotation(side.getOppositeFace());
            block.setBlockData(rotation, false);
            Sign sign = (Sign) block.getState();
            for (Side face: Side.values()){
                sign.getSide(face).line(1, Component.text("Выбор режима"));
                sign.getSide(face).line(2, Component.text("Нажми ПКМ"));
            }
            sign.getPersistentDataContainer().set(MODES_SELECTOR, PersistentDataType.BYTE, (byte) 1);
            sign.setWaxed(true);
            sign.update();
        }
        world.setSpawnLocation(0, SPAWN_Y, 0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event){
        if (event.getEntity().getWorld() == lobbyWorld && isVanillaMob(event.getEntity(), event.getSpawnReason())){
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event){
        if (event.getWorld() == lobbyWorld){
            removeMobs(event.getEntities());
        }
    }

    private void removeMobs(Iterable<? extends Entity> entities){
        for (Entity entity: entities){
            if (isVanillaMob(entity, entity.getEntitySpawnReason())){
                entity.remove();
            }
        }
    }

    private boolean isVanillaMob(Entity entity, CreatureSpawnEvent.SpawnReason reason){
        return entity instanceof Mob && !(entity instanceof NPC)
                && reason != CreatureSpawnEvent.SpawnReason.CUSTOM && !entity.hasMetadata("NPC");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event){
        Player player = event.getPlayer();
        Session session = new Session(player.getConnection());
        session.selectedScale = player.getPersistentDataContainer().get(GUI_SCALE, PersistentDataType.INTEGER);
        sessions.put(player.getUniqueId(), session);
        reportVisit(player, session, 0);
        player.setGameMode(GameMode.ADVENTURE);
        player.setFoodLevel(20);
        player.getPersistentDataContainer().remove(LEGACY_TRUSTED_LOGIN);
        giveCompass(player);
        onPlayer(player, session, () -> player.teleport(spawn()));

        session.busy = true;
        player.retrieveCookie(SESSION_COOKIE).orTimeout(3, TimeUnit.SECONDS).whenComplete((cookie, failure) ->
                onPlayer(player, session, () -> {
                    if (failure != null || cookie == null || cookie.length != 43){
                        session.busy = false;
                        promptLogin(player, session);
                        return;
                    }

                    String token = new String(cookie, StandardCharsets.US_ASCII);
                    complete(player, session, api.session(player, token, session.adEntry), response -> {
                        if (response != null && response.authenticated()){
                            openAuthenticated(player, session, token);
                        }else{
                            promptLogin(player, session);
                        }
                    });
                }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event){
        Session session = sessions.remove(event.getPlayer().getUniqueId());
        if (session != null){
            session.stopSidebarRefresh();
            reportVisit(event.getPlayer(), session, System.currentTimeMillis());
        }
    }

    private void reportVisit(Player player, Session session, long leftAt){
        if (session.adEntry.transferred()){
            return;
        }

        // При выходе отправляем те же данные, даже если игрок не попал ни в один снимок онлайна.
        Map<String, Object> body = session.adEntry.visit(player.getName(), player.getUniqueId().toString(), leftAt);
        api.visit(body).exceptionally(failure -> {
            getLogger().warning("Не удалось отправить подключение к лобби: " + failure.getMessage());
            return null;
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event){
        event.setCancelled(true);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event){
        if (event.getTo() != null && event.getTo().getY() < SPAWN_Y - 4){
            event.setTo(spawn());
        }
    }

    @EventHandler
    public void onFoodLevelChange(FoodLevelChangeEvent event){
        if (event.getEntity() instanceof Player player && event.getFoodLevel() < player.getFoodLevel()){
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event){
        if (event.getEntity() instanceof Player){
            event.setCancelled(true);
        }
    }

    private boolean isModesCompass(ItemStack item){
        return item != null && item.getType() == Material.COMPASS
                && item.getItemMeta().getPersistentDataContainer().has(MODES_SELECTOR, PersistentDataType.BYTE);
    }

    private void giveCompass(Player player){
        PlayerInventory inventory = player.getInventory();
        if (isModesCompass(inventory.getItemInOffHand())){
            return;
        }
        int slot = inventory.getHeldItemSlot();
        ItemStack[] storage = inventory.getStorageContents();
        for (int i = 0; i < storage.length; i++){
            if (isModesCompass(storage[i])){
                ItemStack compass = inventory.getItem(i);
                inventory.setItem(i, inventory.getItem(slot));
                inventory.setItem(slot, compass);
                return;
            }
        }
        ItemStack held = inventory.getItem(slot);
        if (held != null && !held.getType().isAir()){
            int empty = inventory.firstEmpty();
            if (empty < 0){
                return;
            }
            inventory.setItem(empty, held);
        }
        ItemStack compass = new ItemStack(Material.COMPASS);
        compass.editMeta(meta -> {
            meta.displayName(Component.text("Выбор режима · ПКМ", NamedTextColor.AQUA));
            meta.getPersistentDataContainer().set(MODES_SELECTOR, PersistentDataType.BYTE, (byte) 1);
        });
        inventory.setItem(slot, compass);
    }

    @EventHandler
    public void onSelectorUse(PlayerInteractEvent event){
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK){
            return;
        }
        Block block = event.getClickedBlock();
        boolean menuSign = block != null && block.getState() instanceof Sign sign
                && sign.getPersistentDataContainer().has(MODES_SELECTOR, PersistentDataType.BYTE);
        if (!menuSign && !isModesCompass(event.getItem())){
            return;
        }
        event.setCancelled(true);
        if (menuSign && event.getHand() != EquipmentSlot.HAND){
            return;
        }
        Player player = event.getPlayer();
        requestModes(player);
    }

    @EventHandler
    public void onCompassDrop(PlayerDropItemEvent event){
        if (isModesCompass(event.getItemDrop().getItemStack())){
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMenuClose(InventoryCloseEvent event){
        Session session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null && session.menu != null && session.menu.inventory() == event.getInventory()){
            session.menu = null;
            session.waiting = null;
            if (event.getReason() == InventoryCloseEvent.Reason.PLAYER){
                event.getPlayer().sendMessage("Выбор режима: нажми ПКМ компасом или по табличке. Команда: /modes.");
            }
        }
    }

    private void requestModes(Player player){
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.busy){
            player.sendMessage("Подожди, проверяем аккаунт.");
        }else if (session.token == null){
            promptLogin(player, session);
        }else{
            openModes(player, session);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args){
        if (command.getName().equals("lobbyicon")){
            if (sender instanceof RemoteConsoleCommandSender){
                sender.sendMessage(lobbyIcon.command(args));
            }
            return true;
        }
        if (command.getName().equals("lobbymotd")){
            if (sender instanceof RemoteConsoleCommandSender){
                manageMotd(sender, args);
            }
            return true;
        }

        if (!(sender instanceof Player player)){
            return true;
        }

        if (command.getName().equals("modes")){
            requestModes(player);
            return true;
        }
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.busy){
            player.sendMessage("Подожди, проверяем аккаунт.");
            return true;
        }
        if (command.getName().equals("player")){
            changeRole(player, session, args);
            return true;
        }
        if (args.length != 0){
            player.sendMessage("Используй команду без аргументов.");
            return true;
        }
        if (session.token != null){
            openModes(player, session);
            return true;
        }

        promptLogin(player, session);
        return true;
    }

    private void manageMotd(CommandSender sender, String[] args){
        if (args.length == 0){
            String current = lobbyMotd == null ? getServer().getMotd() : lobbyMotd;
            sender.sendMessage("LOBBY_MOTD " + Base64.getEncoder().encodeToString(current.getBytes(StandardCharsets.UTF_8)));
            return;
        }
        if (args.length != 1 || args[0].length() > 480){
            return;
        }

        try{
            String value = new String(Base64.getDecoder().decode(args[0]), StandardCharsets.UTF_8).strip();
            if (value.isBlank() || value.lines().count() > 2){
                return;
            }

            Path directory = getDataFolder().toPath();
            Files.createDirectories(directory);
            Path temp = directory.resolve("motd.txt.tmp");
            Files.writeString(temp, value);
            Files.move(temp, directory.resolve("motd.txt"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            lobbyMotd = value;
            sender.sendMessage("LOBBY_MOTD_SAVED");
        }catch (IllegalArgumentException | IOException exception){
            getLogger().warning("Не удалось сохранить имя лобби: " + exception.getMessage());
        }
    }

    private void changeRole(Player player, Session session, String[] args){
        if (session.token == null){
            promptLogin(player, session);
            return;
        }

        if (args.length != 4 || !args[0].equalsIgnoreCase("role")
                || (!args[1].equalsIgnoreCase("add") && !args[1].equalsIgnoreCase("remove"))){
            player.sendMessage("Используй /player role <add|remove> <роль> <ник>.");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        String role = args[2].toUpperCase(Locale.ROOT);
        String target = args[3];

        complete(player, session, api.changeRole(player, session.token, action, role, target), response -> {
            if (response != null && response.ok()){
                String message = action.equals("add")
                        ? "Игроку " + target + " выдана роль " + role + "."
                        : "У игрока " + target + " снята роль " + role + ", выданная через лобби.";
                player.sendMessage(Component.text(message, NamedTextColor.GREEN));
                return;
            }

            String error = response == null ? null : response.error();
            if ("invalid_session".equals(error)){
                endSession(player, session);
                return;
            }

            String message = switch (error){
                case "forbidden" -> "Роли может менять только администратор.";
                case "account_not_found" -> "Игрок " + target + " ещё не зарегистрирован.";
                case "invalid_role" -> "В лобби доступны роли ALPHA_TEST и BETA_TESTER.";
                case "invalid_player" -> "Проверь ник игрока.";
                case null, default -> "Не удалось изменить роль. Попробуй позже.";
            };
            player.sendMessage(Component.text(message, NamedTextColor.RED));
        });
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event){
        if (!(event.getWhoClicked() instanceof Player player)){
            return;
        }
        Session session = sessions.get(player.getUniqueId());
        if (session == null || session.menu == null || session.menu.inventory() != event.getView().getTopInventory()){
            return;
        }

        event.setCancelled(true);
        Menu menu = session.menu;
        int slot = event.getRawSlot();
        if (session.busy || session.waiting == menu || session.token == null || slot < 0 || slot >= menu.inventory().getSize()){
            return;
        }

        if (menu.pool() != null && slot >= menu.inventory().getSize() - 9){
            int button = slot - (menu.inventory().getSize() - 9);
            if (button == 2){
                openModes(player, session);
            }else if (button == 4 && menu.pool().canJoin()){
                requestEntry(player, session, menu, menu.pool(), slot, System.nanoTime());
            }else if (button == 6){
                openServers(player, session, menu, menu.pool());
            }else if (button == 0 && menu.page() > 0){
                changePage(player, session, menu, menu.page() - 1);
            }else if (button == 8 && (menu.page() + 1) * PAGE_SIZE < menu.modes().size()){
                changePage(player, session, menu, menu.page() + 1);
            }
            return;
        }

        if (menu.modes().size() > MAX_MENU_SIZE && slot >= PAGE_SIZE){
            int page = menu.page();
            if (slot == PAGE_SIZE && page > 0){
                changePage(player, session, menu, page - 1);
            }else if (slot == MAX_MENU_SIZE - 1 && (page + 1) * PAGE_SIZE < menu.modes().size()){
                changePage(player, session, menu, page + 1);
            }
            return;
        }

        int index = menu.page() * PAGE_SIZE + slot;
        if (index >= menu.modes().size()){
            return;
        }

        LobbyApi.Mode mode = menu.modes().get(index);
        if (mode.hasServers()){
            openServers(player, session, menu, mode);
            return;
        }
        if (!mode.canJoin() && !mode.canWake()){
            player.sendMessage(Component.text(unavailableReason(mode), NamedTextColor.RED));
            return;
        }

        requestEntry(player, session, menu, mode, slot, System.nanoTime());
    }

    private void requestEntry(Player player, Session session, Menu menu, LobbyApi.Mode mode, int slot, long started){
        complete(player, session, api.ticket(player, session.token, mode.serverId()), response -> {
            if (session.menu != menu || session.token == null){
                return;
            }

            if ((response != null && response.starting())
                    || (response == null && (mode.canWake() || session.waiting == menu))){
                session.waiting = menu;
                waitForServer(player, session, menu, mode, slot, started);
                return;
            }

            session.waiting = null;
            if (response != null && response.ticket() != null && response.host() != null
                    && !response.host().isBlank() && response.port() > 0 && response.port() <= 65535){
                player.storeCookie(GUI_SCALE, new byte[]{(byte) guiScale(player)});
                player.storeCookie(TICKET_COOKIE, response.ticket().getBytes(StandardCharsets.US_ASCII));
                player.transfer(response.host(), response.port());
            }else if (response != null && "invalid_session".equals(response.error())){
                endSession(player, session);
            }else{
                if (response != null && "maintenance".equals(response.error())){
                    player.sendMessage(Component.text("Сервер закрыт на техработы.", NamedTextColor.RED));
                }else if (response != null && "forbidden".equals(response.error())){
                    player.sendMessage(Component.text("Нет прав для входа на этот сервер.", NamedTextColor.RED));
                }else{
                    player.sendMessage("Сейчас не удалось войти в " + mode.name() + ".");
                }
                if (player.getOpenInventory().getTopInventory() == menu.inventory()){
                    openModes(player, session);
                }
            }
        });
    }

    private void waitForServer(Player player, Session session, Menu menu, LobbyApi.Mode mode, int slot, long started){
        long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started);
        if (seconds >= START_TIMEOUT_SECONDS){
            session.waiting = null;
            player.sendMessage(Component.text("Сервер ещё не готов. Попробуй зайти позже.", NamedTextColor.RED));
            openModes(player, session);
            return;
        }

        Component progress = Component.text("Запуск " + mode.environment().toUpperCase(Locale.ROOT)
                + " · " + seconds + " с", NamedTextColor.GOLD);
        ItemStack clock = new ItemStack(Material.CLOCK);
        clock.editMeta(meta -> {
            meta.displayName(progress);
            meta.lore(List.of(Component.text("Подключим автоматически. Esc отменит ожидание.", NamedTextColor.GRAY)));
        });
        menu.inventory().setItem(slot, clock);
        player.sendActionBar(progress);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (sessions.get(player.getUniqueId()) != session || !player.isOnline() || session.token == null
                    || session.menu != menu || session.waiting != menu){
                return;
            }
            if (session.busy || System.nanoTime() - started >= TimeUnit.SECONDS.toNanos(START_TIMEOUT_SECONDS)){
                waitForServer(player, session, menu, mode, slot, started);
            }else{
                requestEntry(player, session, menu, mode, slot, started);
            }
        }, 40L);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event){
        Session session = sessions.get(event.getWhoClicked().getUniqueId());
        if (session != null && session.menu != null && session.menu.inventory() == event.getView().getTopInventory()){
            event.setCancelled(true);
        }
    }

    private void handlePassword(Player player, Session session, String text){
        boolean change = session.password != null;
        String currentPassword = change ? session.password : text;
        session.password = null;
        CompletableFuture<LobbyApi.Response> request = api.password(player, !session.registered,
                currentPassword, change ? text : null, session.adEntry);
        complete(player, session, request, response -> {
            if (response != null && response.session() != null){
                openAuthenticated(player, session, response.session());
                return;
            }
            if (response != null && "password_change_required".equals(response.error())){
                session.password = currentPassword;
                showPasswordDialog(player, session);
                return;
            }
            if (response != null && "rate_limited".equals(response.error())){
                removePasswordPack(player, session);
                player.sendMessage(Component.text("Слишком много попыток. Попробуй снова через минуту."));
                return;
            }
            if (response != null && "account_exists".equals(response.error())){
                session.registered = true;
                promptLogin(player, session);
                return;
            }
            player.sendMessage(loginText("Войти не удалось. Проверь пароль или попробуй позже."));
            if (session.registered != null){
                showPasswordDialog(player, session);
            }
        });
    }

    private void complete(Player player, Session session, CompletableFuture<LobbyApi.Response> request,
                          Consumer<LobbyApi.Response> action){
        session.busy = true;
        request.whenComplete((response, failure) -> onPlayer(player, session, () -> {
            session.busy = false;
            action.accept(failure == null ? response : null);
        }));
    }

    private void onPlayer(Player player, Session session, Runnable action){
        if (!isEnabled()){
            return;
        }
        Bukkit.getScheduler().runTask(this, () -> {
            if (sessions.get(player.getUniqueId()) == session && player.isOnline()){
                action.run();
            }
        });
    }

    private void requestLobbyPack(Player player, Session session){
        if (session.lobbyPackRequested){
            return;
        }
        session.lobbyPackRequested = true;
        ResourcePackInfo lobbyPack = ResourcePackInfo.resourcePackInfo()
                .uri(api.lobbyPack()).hash("ebf4b7c0650f51558931ab3d645a9b539e28e6b0").build();
        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(lobbyPack)
                .replace(false).required(false)
                .callback((id, status, audience) -> {
                    if (!status.intermediate()){
                        onPlayer(player, session, () -> {
                            session.lobbyPackLoaded = status == ResourcePackStatus.SUCCESSFULLY_LOADED;
                            if (session.pendingScaleRevision == session.dialogRevision){
                                session.pendingScaleRevision = -1;
                                showScalePicker(player, session);
                            }
                        });
                    }
                })
                .build());
    }

    private void refreshSidebar(Player player, Session session){
        String token = session.token;
        api.sidebar(player, token).whenComplete((response, failure) -> onPlayer(player, session, () -> {
            if (!token.equals(session.token) || response == null){
                return;
            }
            if ("invalid_session".equals(response.error())){
                endSession(player, session);
                return;
            }
            if (response.platinum() == null || response.privilege() == null){
                return;
            }
            if (session.sidebar == null){
                session.sidebar = Bukkit.getScoreboardManager().getNewScoreboard();
                Objective objective = session.sidebar.registerNewObjective("lobby", Criteria.DUMMY,
                        Component.text("MulganovCraft", NamedTextColor.GOLD));
                objective.setDisplaySlot(DisplaySlot.SIDEBAR);
                player.setScoreboard(session.sidebar);
            }
            boolean rankChanged = !response.privilege().equals(session.sidebarPrivilege) || response.admin() != session.sidebarAdmin;
            boolean balanceChanged = !response.platinum().equals(session.sidebarPlatinum);
            if (!rankChanged && !balanceChanged){
                return;
            }

            Objective objective = session.sidebar.getObjective("lobby");
            if (balanceChanged){
                Score balance = objective.getScore("platinum");
                balance.setScore(1);
                balance.customName(Component.text("Платина: " + response.platinum(), NamedTextColor.LIGHT_PURPLE));
                session.sidebarPlatinum = response.platinum();
            }
            if (!rankChanged){
                return;
            }

            String rank = switch (response.privilege()){
                case "NONE" -> "Игрок";
                case "LEGEND" -> "Легенда";
                case "TITAN" -> "Титан";
                default -> response.privilege();
            };
            Score privilege = objective.getScore("rank");
            privilege.setScore(2);
            String label = response.admin() && "NONE".equals(response.privilege())
                    ? "Роль: ADMIN" : "Привилегия: " + rank;
            privilege.customName(Component.text(label, NamedTextColor.GOLD));
            if (response.admin() && !"NONE".equals(response.privilege())){
                Score role = objective.getScore("staff_role");
                role.setScore(3);
                role.customName(Component.text("Роль: ADMIN", NamedTextColor.RED));
            }else{
                session.sidebar.resetScores("staff_role");
            }
            Component prefix = Component.empty();
            if (response.admin()) prefix = prefix.append(Component.text("[ADMIN] ", NamedTextColor.RED));
            if (!"NONE".equals(response.privilege())){
                prefix = prefix.append(Component.text("[" + rank + "] ", NamedTextColor.GOLD));
            }
            Component listName = response.admin() || !"NONE".equals(response.privilege())
                    ? prefix.append(Component.text(player.getName(), NamedTextColor.WHITE)) : null;
            if (!java.util.Objects.equals(session.listName, listName)){
                player.playerListName(listName);
                session.listName = listName;
            }
            session.sidebarPrivilege = response.privilege();
            session.sidebarAdmin = response.admin();
        }));
    }

    private void openAuthenticated(Player player, Session session, String token){
        removePasswordPack(player, session);
        session.registered = true;
        session.token = token;
        refreshSidebar(player, session);

        // Период отсчитывается от входа игрока, чтобы не опрашивать Cloud за всё лобби в один тик.
        session.stopSidebarRefresh();
        session.sidebarRefresh = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (sessions.get(player.getUniqueId()) != session || session.token == null || !player.isOnline()){
                session.stopSidebarRefresh();
                return;
            }
            refreshSidebar(player, session);
        }, 600L, 600L);

        player.storeCookie(SESSION_COOKIE, token.getBytes(StandardCharsets.US_ASCII));
        if (session.selectedScale != null){
            player.getPersistentDataContainer().set(GUI_SCALE, PersistentDataType.INTEGER, session.selectedScale);
            openModes(player, session);
        }else{
            showScalePicker(player, session);
        }
    }

    private int guiScale(Player player){
        return player.getPersistentDataContainer().getOrDefault(GUI_SCALE, PersistentDataType.INTEGER, 2);
    }

    private void showScalePicker(Player player, Session session){
        if (Boolean.TRUE.equals(session.lobbyPackLoaded)){
            showCalibration(player, session, session.selectedScale == null ? 2 : session.selectedScale);
        }else if (Boolean.FALSE.equals(session.lobbyPackLoaded)){
            showManualScalePicker(player, session);
        }else{
            int revision = ++session.dialogRevision;
            session.pendingScaleRevision = revision;
            var manual = calibrationButton(player, session, revision, "Выбрать вручную", () -> showManualScalePicker(player, session));
            player.showDialog(Dialog.create(builder -> builder.empty()
                    .base(DialogBase.builder(Component.text("Загрузка рисунка…")).build())
                    .type(DialogType.multiAction(List.of(manual), null, 1))));
            requestLobbyPack(player, session);
        }
    }

    private void showManualScalePicker(Player player, Session session){
        int revision = ++session.dialogRevision;

        int current = session.selectedScale == null ? 2 : session.selectedScale;
        List<ActionButton> choices = new ArrayList<>();
        for (int i = 1; i <= 4; i++){
            int scale = i;
            Component label = Component.text(Integer.toString(scale),
                    scale == current ? NamedTextColor.GREEN : NamedTextColor.WHITE);
            choices.add(ActionButton.builder(label).width(94)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience == player){
                            onPlayer(player, session, () -> {
                                if (session.dialogRevision != revision || session.busy){
                                    return;
                                }
                                session.dialogRevision++;
                                session.selectedScale = scale;
                                if (session.token == null){
                                    promptLogin(player, session);
                                }else{
                                    player.getPersistentDataContainer().set(GUI_SCALE, PersistentDataType.INTEGER, scale);
                                    openModes(player, session);
                                }
                            });
                        }
                    }, ClickCallback.Options.builder().uses(1).build())).build());
        }
        ActionButton help = ActionButton.builder(Component.text("Где посмотреть?")).width(94)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience == player){
                        onPlayer(player, session, () -> {
                            if (session.dialogRevision == revision && !session.busy){
                                showScaleHelp(player, session);
                            }
                        });
                    }
                }, ClickCallback.Options.builder().uses(1).build())).build();
        choices.add(help);
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Размер интерфейса"))
                        .body(List.of(DialogBody.plainMessage(Component.text("Выбери то же число, что в настройках графики Minecraft."), 210)))
                        .build())
                .type(DialogType.multiAction(choices, null, 2))));
    }

    private ActionButton calibrationButton(Player player, Session session, int revision, String title, Runnable action){
        return ActionButton.builder(Component.text(title)).width(102)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience == player){
                        onPlayer(player, session, () -> {
                            if (session.dialogRevision == revision && !session.busy){
                                action.run();
                            }
                        });
                    }
                }, ClickCallback.Options.builder().uses(1).build())).build();
    }

    private void showCalibration(Player player, Session session, int scale){
        int revision = ++session.dialogRevision;
        List<ActionButton> buttons = new ArrayList<>();
        for (int i = 1; i <= 4; i++){
            int candidate = i;
            buttons.add(calibrationButton(player, session, revision, (candidate == scale ? "✓ " : "") + candidate,
                    () -> showCalibration(player, session, candidate)));
        }
        buttons.add(calibrationButton(player, session, revision, "ОК", () -> {

            session.selectedScale = scale;
            if (session.token == null){
                promptLogin(player, session);
            }else{
                player.getPersistentDataContainer().set(GUI_SCALE, PersistentDataType.INTEGER, scale);
                openModes(player, session);
            }
        }));
        buttons.add(calibrationButton(player, session, revision, "Где посмотреть?", () -> showScaleHelp(player, session)));
        // The bitmap's texel density identifies the actual client scale in the font shader.
        // Keep the row width constant while moving the visible glyph relative to its centre.
        var row = Component.text().font(net.kyori.adventure.key.Key.key("mc_lobby", "calibration"))
                .shadowColor(net.kyori.adventure.text.format.ShadowColor.none());
        for (int offset = -3; offset <= 3; offset++){
            if (offset == 0){
                // The negative advances draw the wider target over the middle cell
                // and return the cursor to its original position for the moving diamond.
                row.append(Component.text("\uE006\uE005\uE007", NamedTextColor.WHITE));
            }
            int actual = scale + offset;
            if (actual >= 1 && actual <= 4){
                row.append(Component.text("\uE001", net.kyori.adventure.text.format.TextColor.color(253, 59, 200 + actual)));
            }else{
                row.append(Component.text("\uE002"));
            }
        }
        var target = Component.text("\uE004").font(net.kyori.adventure.key.Key.key("mc_lobby", "calibration"))
                .shadowColor(net.kyori.adventure.text.format.ShadowColor.none());
        // Bitmap glyphs extend below the normal text baseline. Reserve the following
        // lines in the dialog layout so both markers stay clear of the controls.
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Размер интерфейса"))
                        .body(List.of(
                                DialogBody.plainMessage(Component.text("\n\nНажимай цифры от 1 до 4.\nСовмести ромб с белым контуром."), 220),
                                DialogBody.plainMessage(target.append(Component.text("\n \n ").font(net.kyori.adventure.key.Key.key("minecraft", "default"))), 210),
                                DialogBody.plainMessage(row.build().append(Component.text("\n \n ").font(net.kyori.adventure.key.Key.key("minecraft", "default"))), 210),
                                DialogBody.plainMessage(Component.text("Ромб внутри контура? Нажми ОК."), 220)))
                        .build())
                .type(DialogType.multiAction(buttons, null, 2))));
    }

    private void showScaleHelp(Player player, Session session){
        int revision = ++session.dialogRevision;
        Component path = Component.text("Esc → ").append(Component.translatable("menu.options"))
                .append(Component.text(" → ")).append(Component.translatable("options.video"))
                .append(Component.text(" → ")).append(Component.translatable("options.guiScale"));
        ActionButton back = ActionButton.builder(Component.text("К выбору размера"))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience == player){
                        onPlayer(player, session, () -> {
                            if (session.dialogRevision == revision && !session.busy){
                                showScalePicker(player, session);
                            }
                        });
                    }
                }, ClickCallback.Options.builder().uses(1).build())).build();
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text("Где посмотреть масштаб"))
                        .body(List.of(DialogBody.plainMessage(Component.text("Закрой окно и открой меню игры."), 220),
                                DialogBody.plainMessage(path, 220),
                                DialogBody.plainMessage(Component.text("Запомни число. Если стоит «Авто», для точного совпадения выбери в Minecraft число от 1 до 4. Затем вернись в лобби и нажми такое же число."), 220)))
                        .build())
                .type(DialogType.multiAction(List.of(back), null, 1))));
    }

    private void openModes(Player player, Session session){
        complete(player, session, api.modes(player, session.token), response -> {
            if (response != null && response.modes() != null){
                showModes(player, session, response.modes());
            }else if (response != null && "invalid_session".equals(response.error())){
                endSession(player, session);
            }else{
                player.sendMessage("Не удалось загрузить режимы. Попробуй /modes чуть позже.");
            }
        });
    }

    private void showModes(Player player, Session session, List<LobbyApi.Mode> catalog){
        List<LobbyApi.Mode> modes = new ArrayList<>(catalog);
        modes.removeIf(LobbyApi.Mode::permissionDenied);

        if (modes.isEmpty()){
            closeModes(player, session);
            player.sendMessage("Сейчас нет доступных режимов. Попробуй /modes чуть позже.");
            return;
        }

        showModes(player, session, modes, 0, null);
    }

    private void openServers(Player player, Session session, Menu menu, LobbyApi.Mode pool){
        complete(player, session, api.modes(player, session.token), response -> {
            if (session.menu != menu || session.token == null){
                return;
            }
            if (response != null && "invalid_session".equals(response.error())){
                endSession(player, session);
                return;
            }
            if (response != null && response.modes() != null){
                for (LobbyApi.Mode mode: response.modes()){
                    if (pool.serverId().equals(mode.serverId()) && mode.hasServers() && !mode.permissionDenied()){
                        showModes(player, session, mode.servers(), 0, mode);
                        return;
                    }
                }
                // Во время выбора могли закрыть последний доступный сервер.
                showModes(player, session, response.modes());
                return;
            }
            player.sendMessage(Component.text("Список серверов недоступен. Попробуй ещё раз.", NamedTextColor.RED));
        });
    }

    private void showModes(Player player, Session session, List<LobbyApi.Mode> modes, int page, LobbyApi.Mode pool){
        boolean paged = modes.size() > (pool == null ? MAX_MENU_SIZE : PAGE_SIZE);
        int size = paged ? MAX_MENU_SIZE : Math.max(9, ((modes.size() + 8) / 9) * 9);
        if (pool != null && !paged){
            size += 9;
        }
        int first = page * PAGE_SIZE;
        int end = paged ? Math.min(first + PAGE_SIZE, modes.size()) : modes.size();
        String title = pool == null ? "Игровые режимы" : pool.name() + " · Выбор сервера";
        Inventory menu = Bukkit.createInventory(null, size, Component.text(title));
        for (int index = first; index < end; index++){
            LobbyApi.Mode mode = modes.get(index);
            menu.setItem(index - first, pool == null ? modeIcon(mode) : serverIcon(mode));
        }
        if (pool != null){
            menu.setItem(size - 7, button(Material.ARROW, "К режимам"));
            menu.setItem(size - 5, button(pool.canJoin() ? Material.COMPASS : Material.GRAY_DYE,
                    pool.canJoin() ? "Автовыбор сервера" : "Нет свободных мест"));
            menu.setItem(size - 3, button(Material.CLOCK, "Обновить показатели"));
        }

        if (page > 0){
            ItemStack previous = new ItemStack(Material.ARROW);
            previous.editMeta(meta -> meta.displayName(Component.text("Предыдущая страница")));
            menu.setItem(PAGE_SIZE, previous);
        }
        if (end < modes.size()){
            ItemStack next = new ItemStack(Material.ARROW);
            next.editMeta(meta -> meta.displayName(Component.text("Следующая страница")));
            menu.setItem(MAX_MENU_SIZE - 1, next);
        }

        session.menu = new Menu(menu, modes, page, pool);
        player.openInventory(menu);
    }

    private void changePage(Player player, Session session, Menu menu, int page){
        onPlayer(player, session, () -> {
            if (!session.busy && session.menu == menu && player.getOpenInventory().getTopInventory() == menu.inventory()){
                showModes(player, session, menu.modes(), page, menu.pool());
            }
        });
    }

    private ItemStack button(Material material, String name){
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> meta.displayName(Component.text(name, NamedTextColor.AQUA)));
        return item;
    }

    private ItemStack serverIcon(LobbyApi.Mode mode){
        Material wool = mode.maintenance() ? Material.RED_WOOL : switch (mode.health() == null ? "" : mode.health()){
            case "green" -> Material.LIME_WOOL;
            case "yellow" -> Material.YELLOW_WOOL;
            case "red" -> Material.RED_WOOL;
            default -> Material.GRAY_WOOL;
        };
        ItemStack icon = button(wool, mode.name());
        List<Component> lore = new ArrayList<>();
        if (mode.maintenance()){
            lore.add(Component.text("Закрыт на техработы", NamedTextColor.RED));
        }else if (mode.maintenanceSeconds() != null){
            lore.add(Component.text("Запланированы техработы", NamedTextColor.GOLD));
        }

        lore.add(Component.text("Онлайн · " + mode.onlinePlayers() + " / " + mode.maxPlayers(), NamedTextColor.WHITE));
        if (mode.tps() != null && mode.windowMs() != null){
            lore.add(Component.text(String.format(Locale.ROOT, "Средний TPS за %d с · %.2f",
                    Math.round(mode.windowMs() / 1000.0), mode.tps()), NamedTextColor.WHITE));
        }else{
            lore.add(Component.text("Средний TPS · нет данных", NamedTextColor.GRAY));
        }
        if (mode.maintenance()){
            if (mode.canJoin()){
                lore.add(Component.text("Вход по твоей роли разрешён", NamedTextColor.GOLD));
            }else if (mode.maxPlayers() > 0 && mode.onlinePlayers() >= mode.maxPlayers()){
                lore.add(Component.text("Нет свободных мест", NamedTextColor.RED));
            }
        }else if (!mode.canJoin()){
            lore.add(Component.text("Нет свободных мест", NamedTextColor.RED));
        }else{
            if (wool == Material.RED_WOOL){
                lore.add(Component.text("Высокая нагрузка или мало мест", NamedTextColor.RED));
            }else if (wool == Material.YELLOW_WOOL){
                lore.add(Component.text("Повышенная нагрузка", NamedTextColor.YELLOW));
            }else if (wool == Material.GRAY_WOOL){
                lore.add(Component.text("Нет свежих данных о нагрузке", NamedTextColor.GRAY));
            }
            lore.add(Component.text("Нажми, чтобы войти", NamedTextColor.GREEN));
        }
        icon.editMeta(meta -> meta.lore(lore));
        return icon;
    }

    private ItemStack modeIcon(LobbyApi.Mode mode){
        Component environment = switch (mode.environment()){
            case "dev" -> Component.text("В разработке", NamedTextColor.YELLOW);
            case "test" -> Component.text("Сервер тестируется", NamedTextColor.AQUA);
            case "prod" -> Component.text(mode.maintenance() ? "Основной сервер" : "Активный режим", NamedTextColor.GREEN);
            case null, default -> Component.text("Статус неизвестен", NamedTextColor.GRAY);
        };
        List<Component> lore = new ArrayList<>();
        if (mode.serverName() != null && !mode.serverName().equals(mode.name())){
            lore.add(Component.text(mode.serverName(), NamedTextColor.GRAY));
        }
        lore.add(environment);
        if (mode.maintenance()){
            lore.add(Component.text("Закрыт на техработы", NamedTextColor.RED));
            if (mode.canJoin() || mode.canWake()){
                lore.add(Component.text("Тебе разрешён вход", NamedTextColor.GREEN));
            }
        }else if (mode.maintenanceSeconds() != null){
            lore.add(Component.text("Запланированы техработы", NamedTextColor.GOLD));
        }

        if (mode.canWake()){
            String hint = "sleeping".equals(mode.wakeState())
                    ? "Спит · нажми, чтобы запустить" : "Запускается · нажми, чтобы дождаться входа";
            lore.add(Component.text(hint, NamedTextColor.GOLD));
        }else if (!mode.online()){
            if (!mode.maintenance()){
                lore.add(Component.text("Офлайн", NamedTextColor.RED));
            }
        }else if (mode.onlinePlayersKnown()){
            String count = Integer.toString(mode.onlinePlayers());
            if (mode.maxPlayers() > 0){
                count += " / " + mode.maxPlayers();
            }
            lore.add(Component.text("Онлайн · " + count, NamedTextColor.GREEN));
        }else{
            lore.add(Component.text("Онлайн", NamedTextColor.GREEN));
        }

        if (!mode.maintenance() && mode.online() && !mode.canJoin() && !mode.canWake()){
            lore.add(Component.text(unavailableReason(mode), NamedTextColor.RED));
        }

        if (mode.hasServers()){
            lore.add(Component.text("Нажми, чтобы выбрать сервер", NamedTextColor.AQUA));
        }
        ItemStack icon = new ItemStack(mode.canJoin() || mode.canWake() ? Material.COMPASS : Material.GRAY_DYE);
        icon.editMeta(meta -> {
            meta.displayName(Component.text(mode.name()));
            meta.lore(lore);
        });
        return icon;
    }

    private String unavailableReason(LobbyApi.Mode mode){
        if (mode.maintenance()){
            return "Сервер закрыт на техработы.";
        }
        return mode.online() ? "Вход временно недоступен." : "Сервер офлайн.";
    }

    private void endSession(Player player, Session session){
        closeModes(player, session);
        session.stopSidebarRefresh();
        session.token = null;
        if (session.listName != null){
            player.playerListName(null);
            session.listName = null;
        }
        if (session.sidebar != null){
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            session.sidebar = null;
            session.sidebarPrivilege = null;
            session.sidebarPlatinum = null;
            session.sidebarAdmin = false;
        }
        promptLogin(player, session);
    }

    private void closeModes(Player player, Session session){
        Menu menu = session.menu;
        session.menu = null;
        if (menu != null && player.getOpenInventory().getTopInventory() == menu.inventory()){
            player.closeInventory();
        }
    }

    private Location spawn(){
        return new Location(Bukkit.getWorlds().getFirst(), 0.5, SPAWN_Y, 0.5);
    }

    private void promptLogin(Player player, Session session){
        if (session.selectedScale == null){
            showScalePicker(player, session);
            return;
        }
        if (session.registered == null){
            complete(player, session, api.account(player), response -> {
                if (response == null || response.registered() == null){
                    player.sendMessage("Не удалось проверить аккаунт. Повтори /modes чуть позже.");
                    return;
                }
                session.registered = response.registered();
                promptLogin(player, session);
            });
            return;
        }
        showPasswordDialog(player, session);
    }

    private Component loginText(String text){
        return Component.text(text).font(net.kyori.adventure.key.Key.key("bb_login", "label"));
    }

    private void removePasswordPack(Player player, Session session){
        if (session.passwordPack != null){
            player.closeDialog();
            player.removeResourcePacks(session.passwordPack);
            session.passwordPack = null;
            session.passwordPackLoaded = false;
            session.dialogRevision++;
        }
    }

    private void showPasswordDialog(Player player, Session session){
        if (!session.passwordPackLoaded){
            if (session.passwordPack != null){
                return;
            }

            session.passwordPack = UUID.randomUUID();
            ResourcePackInfo pack = ResourcePackInfo.resourcePackInfo().id(session.passwordPack)
                    .uri(api.lobbyPack().resolve("lobby-mask-v2.zip"))
                    .hash("26bad1ab2df70be67dc84fae44ca6a3d2110f6db").build();
            player.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(pack)
                    .replace(false).required(true)
                    .callback((id, status, audience) -> {
                        if (!status.intermediate()){
                            onPlayer(player, session, () -> {
                                if (!id.equals(session.passwordPack) || session.token != null){
                                    return;
                                }
                                if (status != ResourcePackStatus.SUCCESSFULLY_LOADED){
                                    player.kick(Component.text("Для входа разреши загрузку ресурспака и подключись снова."));
                                    return;
                                }

                                session.passwordPackLoaded = true;
                                showPasswordDialog(player, session);
                            });
                        }
                    }).build());
            return;
        }

        boolean change = session.password != null;
        boolean register = !session.registered;
        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.text("password", loginText(change ? "Новый пароль (6–64 символа)" : "Пароль")).maxLength(64).build());
        if (register){
            inputs.add(DialogInput.text("confirm", loginText("Повтори пароль")).maxLength(64).build());
        }
        String title = change ? "Смена пароля" : register ? "Регистрация" : "Вход";
        int revision = ++session.dialogRevision;
        ActionButton submit = ActionButton.builder(loginText(change ? "Сохранить" : register ? "Зарегистрироваться" : "Войти")).width(120)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience != player){
                        return;
                    }
                    String password = view.getText("password");
                    String confirm = register ? view.getText("confirm") : null;
                    onPlayer(player, session, () -> {
                        if (session.dialogRevision != revision || session.busy || session.token != null){
                            return;
                        }
                        if (password == null || password.isEmpty() || password.length() > 64
                                || (register && !password.equals(confirm))){
                            player.sendMessage(loginText(register ? "Введи одинаковый пароль в оба поля." : "Введи пароль."));
                            showPasswordDialog(player, session);
                            return;
                        }
                        handlePassword(player, session, password);
                    });
                }, ClickCallback.Options.builder().uses(1).build())).build();
        ActionButton close = ActionButton.builder(loginText("Закрыть")).width(72)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience == player){
                        onPlayer(player, session, () -> {
                            if (session.dialogRevision == revision && !session.busy && session.token == null){
                                session.password = null;
                                removePasswordPack(player, session);
                            }
                        });
                    }
                }, ClickCallback.Options.builder().uses(1).build())).build();
        // The vanilla client lays out form controls from the top of the scrollable body.
        // The registration form has an extra input, so it needs less space above it.
        int scale = session.selectedScale == null ? 2 : session.selectedScale;
        ActionButton resize = ActionButton.builder(loginText("Настроить размер · " + scale)).width(140)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience == player){
                        onPlayer(player, session, () -> {
                            if (session.dialogRevision == revision && !session.busy && session.token == null){
                                removePasswordPack(player, session);
                                showScalePicker(player, session);
                            }
                        });
                    }
                }, ClickCallback.Options.builder().uses(1).build())).build();
        int spacerLines = scale >= 3 ? 0 : (register ? 7 : 8);
        List<DialogBody> spacing = spacerLines == 0 ? List.of() : List.of(
                DialogBody.plainMessage(loginText(" \n".repeat(spacerLines - 1) + " ")));
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(loginText(title)).body(spacing).inputs(inputs).build())
                .type(DialogType.multiAction(List.of(submit, resize), close, 2))));
    }

    private static class Session {
        private Integer selectedScale;
        private int dialogRevision;
        private int pendingScaleRevision = -1;
        private UUID passwordPack;
        private boolean passwordPackLoaded;
        private boolean lobbyPackRequested;
        private Boolean lobbyPackLoaded;
        private final String analyticsId = UUID.randomUUID().toString();
        private final long joinedAt = System.currentTimeMillis();
        private final LobbyApi.AdEntry adEntry;
        private BukkitTask sidebarRefresh;
        private Scoreboard sidebar;
        private String sidebarPrivilege;
        private Long sidebarPlatinum;
        private boolean sidebarAdmin;
        private Component listName;
        private String token;
        private String password;
        private Boolean registered;
        private boolean busy;
        private Menu menu;
        private Menu waiting;

        private Session(PlayerConnection connection){
            adEntry = LobbyApi.AdEntry.from(analyticsId, joinedAt, connection.getVirtualHost(), connection.isTransferred());
        }

        private void stopSidebarRefresh(){
            if (sidebarRefresh != null){
                sidebarRefresh.cancel();
                sidebarRefresh = null;
            }
        }
    }

    private record Menu(Inventory inventory, List<LobbyApi.Mode> modes, int page, LobbyApi.Mode pool) {
    }
}
