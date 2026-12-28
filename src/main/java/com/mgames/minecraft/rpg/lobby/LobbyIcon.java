package com.mgames.minecraft.rpg.lobby;

import org.bukkit.util.CachedServerIcon;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;

final class LobbyIcon {

    private static final int MAX_BYTES = 32768;
    private static final int READ_SIZE = 1600;
    private static final int WRITE_SIZE = 440;
    private static final int MAX_PARTS = ((MAX_BYTES + 2) / 3 * 4 + WRITE_SIZE - 1) / WRITE_SIZE;

    private final LobbyPlugin plugin;
    private final Path file;
    private volatile CachedServerIcon icon;
    private String encoded;
    private String uploadId;
    private int total;
    private final StringBuilder upload = new StringBuilder();

    LobbyIcon(LobbyPlugin plugin){
        this.plugin = plugin;
        file = plugin.getDataFolder().toPath().resolve("server-icon.png");
    }

    CachedServerIcon current(){
        return icon;
    }

    void load(){
        if (Files.isRegularFile(file)){
            try (InputStream stream = Files.newInputStream(file)){
                apply(stream.readNBytes(MAX_BYTES + 1), false);
                return;
            }catch (Exception exception){
                plugin.getLogger().warning("Не удалось загрузить иконку лобби: " + exception.getMessage());
            }
        }

        try (InputStream stream = plugin.getResource("server-icon.png")){
            if (stream != null){
                apply(stream.readNBytes(MAX_BYTES + 1), false);
            }
        }catch (Exception exception){
            plugin.getLogger().warning("Не удалось загрузить стандартную иконку лобби: " + exception.getMessage());
        }
    }

    synchronized String command(String[] args){
        try{
            if (args.length == 2 && args[0].equals("get") && encoded != null){
                int index = Integer.parseInt(args[1]);
                int count = (encoded.length() + READ_SIZE - 1) / READ_SIZE;
                if (index >= 0 && index < count){
                    int start = index * READ_SIZE;
                    return "ICON " + count + " " + encoded.substring(start, Math.min(start + READ_SIZE, encoded.length()));
                }
            }
            if (args.length == 5 && args[0].equals("put") && args[1].matches("[0-9a-f]{16}")){
                return put(args[1], Integer.parseInt(args[2]), Integer.parseInt(args[3]), args[4]);
            }
        }catch (IllegalArgumentException exception){
            return "ICON_INVALID";
        }catch (Exception exception){
            plugin.getLogger().warning("Не удалось сменить иконку лобби: " + exception.getMessage());
            return "ICON_ERROR";
        }
        return "ICON_INVALID";
    }

    private String put(String id, int index, int count, String part) throws Exception{
        if (count < 1 || count > MAX_PARTS || index < 0 || index >= count
                || part.isEmpty() || part.length() > WRITE_SIZE || (index < count - 1 && part.length() != WRITE_SIZE)){
            return "ICON_INVALID";
        }
        if (index == 0){
            uploadId = id;
            total = count;
            upload.setLength(0);
        }
        if (!id.equals(uploadId) || count != total || upload.length() != index * WRITE_SIZE){
            return "ICON_INVALID";
        }

        upload.append(part);
        if (index + 1 < count){
            return "ICON_OK";
        }

        uploadId = null;
        apply(Base64.getDecoder().decode(upload.toString()), true);
        return "ICON_SAVED";
    }

    private void apply(byte[] bytes, boolean save) throws Exception{
        if (bytes.length > MAX_BYTES){
            throw new IllegalArgumentException("PNG > 32 KiB");
        }

        BufferedImage image;
        ImageReader reader = ImageIO.getImageReadersByFormatName("PNG").next();
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
            reader.setInput(input, true, true);
            if (reader.getWidth(0) != 64 || reader.getHeight(0) != 64){
                throw new IllegalArgumentException("PNG 64x64");
            }
            image = reader.read(0);
        }catch (IOException exception){
            throw new IllegalArgumentException("PNG", exception);
        }finally{
            reader.dispose();
        }

        CachedServerIcon next = plugin.getServer().loadServerIcon(image);
        if (save){
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "icon-", ".tmp");
            try{
                Files.write(temp, bytes);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }finally{
                Files.deleteIfExists(temp);
            }
        }
        encoded = Base64.getEncoder().encodeToString(bytes);
        icon = next;
    }
}
