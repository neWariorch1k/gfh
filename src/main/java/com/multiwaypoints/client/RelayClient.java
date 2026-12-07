package com.multiwaypoints.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.multiwaypoints.PingType;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** WebSocket connection to the relay server. Independent of the Minecraft server and its version. */
public final class RelayClient {
	private static final HttpClient HTTP = HttpClient.newHttpClient();
	private static volatile WebSocket socket;
	private static volatile boolean connecting;
	private static volatile long nextAttempt;
	private static volatile String connectedKey = "";

	private RelayClient() {
	}

	public static boolean isConnected() {
		return socket != null;
	}

	/** Called every client tick: connects while in a world, disconnects outside of one. */
	public static void tick(Minecraft mc) {
		boolean inWorld = mc.player != null && mc.level != null;
		if (!inWorld) {
			disconnect();
			return;
		}
		if (socket == null && !connecting && System.currentTimeMillis() >= nextAttempt) {
			connect(mc);
		}
	}

	/** Call when the wheel opens: applies edits of config/multiwaypoints.json. */
	public static void reloadIfConfigChanged() {
		if (!key(Config.load()).equals(connectedKey)) {
			disconnect();
			nextAttempt = 0;
		}
	}

	public static boolean sendPing(PingType type, Vec3 pos, String dim, boolean toParty) {
		WebSocket ws = socket;
		if (ws == null) {
			return false;
		}
		JsonObject o = new JsonObject();
		if (toParty) {
			o.addProperty("t", "marker");
			o.addProperty("a", "set");
			o.addProperty("id", java.util.UUID.randomUUID().toString());
		} else {
			o.addProperty("t", "ping");
			o.addProperty("scope", "all");
		}
		o.addProperty("kind", type.ordinal());
		o.addProperty("x", pos.x);
		o.addProperty("y", pos.y);
		o.addProperty("z", pos.z);
		o.addProperty("dim", dim);
		ws.sendText(o.toString(), true);
		return true;
	}

	/** Sends a party control operation to the authoritative relay. */
	public static boolean sendPartyAction(String action, String field, String value) {
		WebSocket ws = socket;
		if (ws == null) return false;
		JsonObject o = new JsonObject();
		o.addProperty("t", "party");
		o.addProperty("a", action);
		if (field != null && value != null) o.addProperty(field, value);
		ws.sendText(o.toString(), true);
		return true;
	}

	public static boolean sendPartyCreate(String name) { return sendPartyAction("create", "name", name); }
	public static boolean sendPartyInvite(String playerUuid) { return sendPartyAction("invite", "target", playerUuid); }
	public static boolean sendPartyRespond(String partyId, boolean accept) {
		WebSocket ws = socket;
		if (ws == null) return false;
		JsonObject o = new JsonObject(); o.addProperty("t", "party"); o.addProperty("a", "respond");
		o.addProperty("partyId", partyId); o.addProperty("accept", accept); ws.sendText(o.toString(), true); return true;
	}
	public static boolean sendPartyTargetAction(String action, String playerUuid) { return sendPartyAction(action, "target", playerUuid); }
	public static boolean sendPartyLeave() { return sendPartyAction("leave", null, null); }
	public static boolean sendPartyDisband() { return sendPartyAction("disband", null, null); }
	public static boolean requestPartyState() { return sendPartyAction("list", null, null); }

	public static boolean removeMarker(String id) {
		WebSocket ws = socket;
		if (ws == null) return false;
		JsonObject o = new JsonObject(); o.addProperty("t", "marker"); o.addProperty("a", "remove"); o.addProperty("id", id);
		ws.sendText(o.toString(), true); return true;
	}

	private static String key(Config c) {
		return c.relayUrl + "|" + c.channel + "|" + c.token;
	}

	private static void disconnect() {
		WebSocket ws = socket;
		socket = null;
		connecting = false;
		if (ws != null) {
			ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
		}
	}

	private static void connect(Minecraft mc) {
		Config cfg = Config.load();
		connectedKey = key(cfg);
		String name = mc.player.getName().getString();
		connecting = true;
		try {
			HTTP.newWebSocketBuilder()
					.connectTimeout(Duration.ofSeconds(8))
					.buildAsync(URI.create(cfg.relayUrl), new Listener(cfg, name, mc.player.getUUID().toString()))
					.whenComplete((ws, err) -> {
						if (err != null) {
							connecting = false;
							nextAttempt = System.currentTimeMillis() + 10_000;
						}
					});
		} catch (RuntimeException e) { // bad URL etc.
			connecting = false;
			nextAttempt = System.currentTimeMillis() + 30_000;
		}
	}

	private static void lost(WebSocket ws) {
		if (socket == ws) {
			socket = null;
		}
		connecting = false;
		nextAttempt = Math.max(nextAttempt, System.currentTimeMillis() + 5_000);
	}

	private static void handle(String text) {
		try {
			JsonObject o = JsonParser.parseString(text).getAsJsonObject();
			String t = o.get("t").getAsString();
			Minecraft mc = Minecraft.getInstance();
			if (t.equals("ping")) {
				PingType type = PingType.byId(o.get("kind").getAsInt());
				if (type == null) {
					return;
				}
				String owner = o.get("owner").getAsString();
				Vec3 pos = new Vec3(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble());
				String dim = o.get("dim").getAsString();
				mc.execute(() -> ClientMarkers.add(owner, type, pos, dim));
			} else if (t.equals("marker_set")) {
				JsonObject m = o.getAsJsonObject("marker");
				PingType type = PingType.byId(m.get("kind").getAsInt());
				if (type != null) mc.execute(() -> ClientMarkers.addShared(m.get("id").getAsString(),
						m.get("ownerName").getAsString(), type,
						new Vec3(m.get("x").getAsDouble(), m.get("y").getAsDouble(), m.get("z").getAsDouble()),
						m.get("dim").getAsString()));
			} else if (t.equals("marker_remove")) {
				String id = o.get("id").getAsString(); mc.execute(() -> ClientMarkers.removeShared(id));
			} else if (t.equals("marker_snapshot")) {
				mc.execute(() -> {
					ClientMarkers.clearShared();
					for (var element : o.getAsJsonArray("markers")) {
						JsonObject m = element.getAsJsonObject(); PingType type = PingType.byId(m.get("kind").getAsInt());
						if (type != null) ClientMarkers.addShared(m.get("id").getAsString(), m.get("ownerName").getAsString(), type,
								new Vec3(m.get("x").getAsDouble(), m.get("y").getAsDouble(), m.get("z").getAsDouble()), m.get("dim").getAsString());
					}
					if (ClientCompat.currentScreen(mc) instanceof PartyScreen screen) screen.refresh();
				});
			} else if (t.equals("party_state")) {
				ClientState.Party party = null;
				if (o.has("party") && o.get("party").isJsonObject()) {
					JsonObject p = o.getAsJsonObject("party");
					java.util.ArrayList<ClientState.Member> members = new java.util.ArrayList<>();
					for (var e : p.getAsJsonArray("members")) { JsonObject m = e.getAsJsonObject(); members.add(new ClientState.Member(m.get("uuid").getAsString(), m.get("name").getAsString(), m.get("leader").getAsBoolean())); }
					party = new ClientState.Party(p.get("id").getAsString(), p.get("name").getAsString(), p.get("leader").getAsString(), java.util.List.copyOf(members));
				}
				ClientState.Party result = party;
				mc.execute(() -> { ClientState.party = result; if (ClientCompat.currentScreen(mc) instanceof PartyScreen screen) screen.refresh(); });
			} else if (t.equals("invites")) {
				java.util.ArrayList<ClientState.Invite> list = new java.util.ArrayList<>();
				for (var e : o.getAsJsonArray("invites")) { JsonObject i = e.getAsJsonObject(); list.add(new ClientState.Invite(i.get("partyId").getAsString(), i.get("partyName").getAsString(), i.get("fromName").getAsString())); }
				java.util.List<ClientState.Invite> result = java.util.List.copyOf(list); mc.execute(() -> { ClientState.invites = result; if (ClientCompat.currentScreen(mc) instanceof PartyScreen screen) screen.refresh(); });
			} else if (t.equals("players")) {
				java.util.ArrayList<ClientState.Player> list = new java.util.ArrayList<>();
				for (var e : o.getAsJsonArray("players")) { JsonObject p = e.getAsJsonObject(); list.add(new ClientState.Player(p.get("uuid").getAsString(), p.get("name").getAsString())); }
				java.util.List<ClientState.Player> result = java.util.List.copyOf(list); mc.execute(() -> { ClientState.players = result; if (ClientCompat.currentScreen(mc) instanceof PartyScreen screen) screen.refresh(); });
			} else if (t.equals("party_removed") || t.equals("party_disbanded") || t.equals("party_left")) {
				mc.execute(() -> { ClientState.party = null; ClientMarkers.clearShared(); RelayClient.requestPartyState(); });
			} else if (t.equals("err")) {
				String code = o.get("code").getAsString();
				if (code.equals("bad_auth")) {
					nextAttempt = System.currentTimeMillis() + 60_000;
				}
				mc.execute(() -> {
					if (mc.player != null) {
						mc.player.displayClientMessage(Component.translatable("multiwaypoints.relay.err." + code), true);
					}
				});
			}
		} catch (RuntimeException ignored) {
			// malformed message
		}
	}

	private static final class Listener implements WebSocket.Listener {
		private final Config cfg;
		private final String name;
		private final String uuid;
		private final StringBuilder buffer = new StringBuilder();

		Listener(Config cfg, String name, String uuid) {
			this.cfg = cfg;
			this.name = name;
			this.uuid = uuid;
		}

		@Override
		public void onOpen(WebSocket ws) {
			socket = ws;
			connecting = false;
			JsonObject hello = new JsonObject();
			hello.addProperty("t", "hello");
			hello.addProperty("name", name);
			hello.addProperty("uuid", uuid);
			hello.addProperty("channel", cfg.channel);
			hello.addProperty("token", cfg.token);
			ws.sendText(hello.toString(), true);
			ws.sendText("{\"t\":\"party\",\"a\":\"list\"}", true);
			ws.request(1);
		}

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			buffer.append(data);
			if (last) {
				String msg = buffer.toString();
				buffer.setLength(0);
				handle(msg);
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
			lost(ws);
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			lost(ws);
		}
	}
}
