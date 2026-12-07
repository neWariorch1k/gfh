package com.multiwaypoints.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Four-tab manager for party membership, online players, shared markers and relay settings. */
public final class PartyScreen extends Screen {
	private enum Tab { PARTY, PLAYERS, WAYPOINTS, SETTINGS }
	private final Tab tab;
	private int left;

	public PartyScreen() { this(Tab.PARTY); }
	private PartyScreen(Tab tab) { super(Component.literal("MultiWaypoints+")); this.tab = tab; }
	private void open(Tab next) { RelayClient.requestPartyState(); ClientCompat.openScreen(this.minecraft, new PartyScreen(next)); }
	public void refresh() { ClientCompat.openScreen(this.minecraft, new PartyScreen(this.tab)); }

	@Override
	protected void init() {
		left = this.width / 2 - 150;
		Tab[] tabs = Tab.values();
		String[] labels = {"Party", "Players", "Waypoints", "Settings"};
		for (int i = 0; i < tabs.length; i++) {
			final Tab selected = tabs[i];
			this.addRenderableWidget(Button.builder(Component.literal((tab == selected ? "[ " : "") + labels[i] + (tab == selected ? " ]" : "")), b -> open(selected))
					.bounds(left + i * 76, 34, 72, 20).build());
		}
		this.addRenderableWidget(Button.builder(Component.literal("Refresh"), b -> RelayClient.requestPartyState())
				.bounds(left + 206, 10, 94, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("Close"), b -> this.onClose())
				.bounds(this.width / 2 - 45, this.height - 28, 90, 20).build());

		switch (tab) {
			case PARTY -> buildPartyTab();
			case PLAYERS -> buildPlayersTab();
			case WAYPOINTS -> buildWaypointsTab();
			case SETTINGS -> buildSettingsTab();
		}
	}

	private boolean isLeader() {
		return ClientState.party != null && this.minecraft != null && this.minecraft.player != null
				&& ClientState.party.leader().equals(this.minecraft.player.getUUID().toString());
	}

	private void buildPartyTab() {
		ClientState.Party party = ClientState.party;
		int y = 66;
		if (party == null) {
			this.addRenderableWidget(Button.builder(Component.literal("Create party"), b -> {
				RelayClient.sendPartyCreate("My Party"); RelayClient.requestPartyState();
			}).bounds(left, y, 145, 20).build());
		} else {
			this.addRenderableWidget(Button.builder(Component.literal("Leave party"), b -> {
				RelayClient.sendPartyLeave(); ClientState.party = null; ClientMarkers.clearShared(); RelayClient.requestPartyState();
			}).bounds(left, y, 145, 20).build());
			if (isLeader()) this.addRenderableWidget(Button.builder(Component.literal("Disband party"), b -> {
				RelayClient.sendPartyDisband(); ClientState.party = null; ClientMarkers.clearShared(); RelayClient.requestPartyState();
			}).bounds(left + 155, y, 145, 20).build());
			y = 142;
			List<ClientState.Member> members = party.members();
			for (int i = 0; i < Math.min(7, members.size()); i++) {
				ClientState.Member m = members.get(i);
				if (!isLeader() || m.leader()) continue;
				int rowY = y + i * 22;
				this.addRenderableWidget(Button.builder(Component.literal("Promote " + m.name()), b -> {
					RelayClient.sendPartyTargetAction("transfer", m.uuid()); RelayClient.requestPartyState();
				}).bounds(left, rowY, 145, 20).build());
				this.addRenderableWidget(Button.builder(Component.literal("Kick " + m.name()), b -> {
					RelayClient.sendPartyTargetAction("kick", m.uuid()); RelayClient.requestPartyState();
				}).bounds(left + 155, rowY, 145, 20).build());
			}
		}
		int inviteY = this.height - 82;
		for (int i = 0; i < Math.min(2, ClientState.invites.size()); i++) {
			ClientState.Invite invite = ClientState.invites.get(i);
			int rowY = inviteY + i * 22;
			this.addRenderableWidget(Button.builder(Component.literal("Join " + invite.partyName()), b -> {
				RelayClient.sendPartyRespond(invite.partyId(), true); RelayClient.requestPartyState();
			}).bounds(left, rowY, 145, 20).build());
			this.addRenderableWidget(Button.builder(Component.literal("Reject invite"), b -> {
				RelayClient.sendPartyRespond(invite.partyId(), false); RelayClient.requestPartyState();
			}).bounds(left + 155, rowY, 145, 20).build());
		}
	}

	private void buildPlayersTab() {
		if (!isLeader()) return;
		ClientState.Party party = ClientState.party;
		int y = 66, shown = 0;
		for (ClientState.Player player : ClientState.players) {
			if (this.minecraft != null && this.minecraft.player != null && player.uuid().equals(this.minecraft.player.getUUID().toString())) continue;
			if (party != null && party.members().stream().anyMatch(m -> m.uuid().equals(player.uuid()))) continue;
			if (shown >= 9) break;
			int rowY = y + shown++ * 23;
			this.addRenderableWidget(Button.builder(Component.literal("Invite " + player.name()), b -> {
				RelayClient.sendPartyInvite(player.uuid()); RelayClient.requestPartyState();
			}).bounds(left, rowY, 190, 20).build());
		}
	}

	private void buildWaypointsTab() {
		List<ClientMarkers.Marker> markers = new ArrayList<>();
		for (ClientMarkers.Marker m : ClientMarkers.active()) if (m.shared()) markers.add(m);
		String localUuid = this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.getUUID().toString() : "";
		boolean leader = isLeader();
		int row = 0;
		for (ClientMarkers.Marker marker : markers) {
			if (!leader && !marker.owner().equals(localUuid)) continue;
			if (row >= 9) break;
			int y = 66 + row++ * 23;
			this.addRenderableWidget(Button.builder(Component.literal("Remove " + marker.type().name() + " — " + marker.owner()), b -> {
				if (RelayClient.removeMarker(marker.id())) ClientMarkers.removeShared(marker.id());
			}).bounds(left, y, 245, 20).build());
		}
	}

	private void buildSettingsTab() {
		// Config is deliberately file-based so relay credentials are not exposed in a public GUI.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.text(this.font, this.title, left, 12, 0xFFFFFFFF, true);
		ClientState.Party p = ClientState.party;
		switch (tab) {
			case PARTY -> {
				if (p == null) g.text(this.font, "Not in a party. Create one or accept an invite.", left, 94, 0xFFE0E0E0, true);
				else {
					g.text(this.font, "Party: " + p.name() + "  " + p.members().size() + "/30", left, 94, 0xFFFFFFFF, true);
					g.text(this.font, "Leader: " + p.members().stream().filter(ClientState.Member::leader).map(ClientState.Member::name).findFirst().orElse("?"), left, 108, 0xFFBBBBBB, true);
					g.text(this.font, isLeader() ? "Manage members:" : "Members:", left, 122, 0xFFBBBBBB, true);
					if (!isLeader()) for (int i = 0; i < Math.min(7, p.members().size()); i++) {
						ClientState.Member m = p.members().get(i);
						g.text(this.font, (m.leader() ? "★ " : "• ") + m.name(), left + 4, 137 + i * 22, 0xFFE0E0E0, true);
					}
				}
				g.text(this.font, "Invitations: " + ClientState.invites.size(), left, this.height - 91, 0xFFBBBBBB, true);
			}
			case PLAYERS -> g.text(this.font, isLeader() ? "Online in this relay channel — invite a player:" : "Only the party leader can invite players.", left, 66, 0xFFE0E0E0, true);
			case WAYPOINTS -> g.text(this.font, "Shared markers — remove buttons appear below:", left, 66, 0xFFE0E0E0, true);
			case SETTINGS -> {
				g.text(this.font, "Edit config/multiwaypoints.json to change:", left, 98, 0xFFE0E0E0, true);
				g.text(this.font, "relayUrl — WebSocket relay address", left, 116, 0xFFBBBBBB, true);
				g.text(this.font, "channel — group of players sharing the relay", left, 132, 0xFFBBBBBB, true);
				g.text(this.font, "token — optional server operator token", left, 148, 0xFFBBBBBB, true);
				g.text(this.font, "Party passwords are not used.", left, 172, 0xFFBBBBBB, true);
			}
		}
	}

	@Override public boolean isPauseScreen() { return false; }
}
