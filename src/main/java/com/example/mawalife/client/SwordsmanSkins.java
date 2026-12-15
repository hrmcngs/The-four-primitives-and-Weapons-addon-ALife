package com.example.mawalife.client;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.SwordsmanAppearance;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class SwordsmanSkins {
    private static final ResourceLocation BASE = new ResourceLocation(MawAlifeAddon.MODID, "textures/entity/wandering_swordsman.png");
    private static final Map<Integer, ResourceLocation> CACHE = new HashMap<>();
    private static boolean failed;
    private SwordsmanSkins() {}
    static ResourceLocation skin(WanderingSwordsmanEntity entity) {
        int key = entity.getHairColorIndex() * SwordsmanAppearance.EYES.length + entity.getEyeColorIndex();
        if (failed) return BASE;
        return CACHE.computeIfAbsent(key, ignored -> create(entity, key));
    }
    private static ResourceLocation create(WanderingSwordsmanEntity entity, int key) {
        var mc = Minecraft.getInstance();
        NativeImage image = null;
        try (var input = mc.getResourceManager().open(BASE)) {
            image = NativeImage.read(input);
            // Resource packs with a different layout remain usable with their original skin.
            if (image.getWidth() != 64 || image.getHeight() != 64) { image.close(); return BASE; }
            int hair = SwordsmanAppearance.HAIR[entity.getHairColorIndex()];
            int eye = SwordsmanAppearance.EYES[entity.getEyeColorIndex()];
            for (int y = 0; y < 16; y++) for (int x = 0; x < 64; x++) {
                int abgr = image.getPixelRGBA(x, y);
                int rgb = swap(abgr & 0xffffff);
                if (SwordsmanAppearance.hairUv(x % 32, y, rgb)) rgb = SwordsmanAppearance.hairPixel(rgb, hair);
                else if (SwordsmanAppearance.irisUv(x, y)) {
                    double shade = y == 13 ? .65 : 1.0;
                    rgb = (int)((eye >> 16 & 255) * shade) << 16 | (int)((eye >> 8 & 255) * shade) << 8 | (int)((eye & 255) * shade);
                } else continue;
                image.setPixelRGBA(x, y, abgr & 0xff000000 | swap(rgb));
            }
            return mc.getTextureManager().register("maw_swordsman_" + key, new DynamicTexture(image));
        } catch (IOException | RuntimeException error) {
            if (image != null) image.close();
            failed = true;
            MawAlifeAddon.LOGGER.warn("Cannot create swordsman appearance; using original skin", error);
            return BASE;
        }
    }
    private static int swap(int rgb) { return (rgb & 255) << 16 | rgb & 0xff00 | rgb >> 16 & 255; }
    static void clear() {
        var textures = Minecraft.getInstance().getTextureManager();
        CACHE.values().stream().filter(id -> !id.equals(BASE)).distinct().forEach(textures::release);
        CACHE.clear(); failed = false;
    }
}
