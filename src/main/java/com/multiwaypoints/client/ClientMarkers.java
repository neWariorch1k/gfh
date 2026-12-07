package com.multiwaypoints.client;

import com.multiwaypoints.PingType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

public final class ClientMarkers {
	public static final long LIFETIME_MS = 30_000;
	public static final int MAX_PER_OWNER = 3;
	public record Marker(String id, String owner, PingType type, Vec3 pos, String dim, long expiresAt, boolean shared) {}
	private static final List<Marker> MARKERS = new ArrayList<>();
	private ClientMarkers() {}

	public static void add(String owner, PingType type, Vec3 pos, String dim) {
		prune(); MARKERS.add(new Marker("", owner, type, pos, dim, System.currentTimeMillis() + LIFETIME_MS, false));
		int count = 0;
		for (int i = MARKERS.size() - 1; i >= 0; i--) if (!MARKERS.get(i).shared() && MARKERS.get(i).owner().equals(owner) && ++count > MAX_PER_OWNER) MARKERS.remove(i);
	}
	public static void addShared(String id, String owner, PingType type, Vec3 pos, String dim) {
		removeShared(id); MARKERS.add(new Marker(id, owner, type, pos, dim, Long.MAX_VALUE, true));
	}
	public static void removeShared(String id) { MARKERS.removeIf(m -> m.shared() && m.id().equals(id)); }
	public static void clearShared() { MARKERS.removeIf(Marker::shared); }
	public static List<Marker> active() { prune(); return MARKERS; }
	public static void clear() { MARKERS.clear(); }
	private static void prune() { long now = System.currentTimeMillis(); MARKERS.removeIf(m -> !m.shared() && m.expiresAt() <= now); }
}
