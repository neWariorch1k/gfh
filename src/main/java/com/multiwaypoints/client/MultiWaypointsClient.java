package com.multiwaypoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.multiwaypoints.MultiWaypoints;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class MultiWaypointsClient implements ClientModInitializer {
	private static KeyMapping openWheelKey;
	private static KeyMapping openPartyKey;

	@Override
	public void onInitializeClient() {
		Config.load(); // creates config/multiwaypoints.json on first start

		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath(MultiWaypoints.MOD_ID, "main"));
		openWheelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.multiwaypoints.open_wheel", InputConstants.Type.KEYSYM, InputConstants.KEY_V, category));
		openPartyKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.multiwaypoints.open_party", InputConstants.Type.KEYSYM, InputConstants.KEY_P, category));

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MultiWaypoints.MOD_ID, "markers"),
				MarkerRenderer::extract);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			RelayClient.tick(mc);
			if (mc.player == null) {
				ClientMarkers.clear();
				ClientState.reset();
			}
			while (openPartyKey.consumeClick()) {
				if (mc.player == null || ClientCompat.currentScreen(mc) != null) continue;
				RelayClient.reloadIfConfigChanged();
				RelayClient.requestPartyState();
				ClientCompat.openScreen(mc, new PartyScreen());
			}
			while (openWheelKey.consumeClick()) {
				if (mc.player == null || ClientCompat.currentScreen(mc) != null) {
					continue;
				}
				Vec3 target = findTarget(mc);
				if (target == null) {
					mc.player.displayClientMessage(Component.translatable("multiwaypoints.no_target"), true);
					continue;
				}
				RelayClient.reloadIfConfigChanged();
				ClientCompat.openScreen(mc, new PingWheelScreen(target));
			}
		});
	}

	/** Point the player is looking at (block or fluid, up to 256 blocks). */
	private static Vec3 findTarget(Minecraft mc) {
		HitResult hit = mc.player.pick(256.0, 1.0F, false);
		if (hit.getType() == HitResult.Type.MISS) {
			return null;
		}
		return hit.getLocation().add(0.0, 0.5, 0.0);
	}
}
