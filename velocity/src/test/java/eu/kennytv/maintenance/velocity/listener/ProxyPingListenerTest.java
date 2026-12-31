/*
 * This file is part of Maintenance - https://github.com/kennytv/Maintenance
 * Copyright (C) 2018-2024 kennytv (https://github.com/kennytv)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package eu.kennytv.maintenance.velocity.listener;

import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.config.ProxyConfig;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import com.velocitypowered.api.proxy.server.ServerPing;
import eu.kennytv.maintenance.api.MaintenanceProvider;
import eu.kennytv.maintenance.core.MaintenancePlugin;
import eu.kennytv.maintenance.core.config.Config;
import eu.kennytv.maintenance.core.proxy.MaintenanceProxyPlugin;
import eu.kennytv.maintenance.core.proxy.SettingsProxy;
import eu.kennytv.maintenance.velocity.MaintenanceVelocityPlugin;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProxyPingListenerTest {
    private static final String NORMAL_MOTD = "Normal Server MOTD";
    private static final String NORMAL_VERSION = "Velocity 3.4.0";

    private Map<String, List<String>> forcedHosts;
    private Map<String, RegisteredServer> registeredServers;
    private MaintenanceVelocityPlugin plugin;
    private SettingsProxy settings;
    private ProxyPingListener listener;

    @BeforeAll
    void initPlugin(@TempDir final Path tempDir) throws Exception {
        forcedHosts = new LinkedHashMap<>();
        registeredServers = new HashMap<>();

        final ProxyConfig proxyConfig = createProxyConfig();
        final ProxyServer proxyServer = createProxyServer(proxyConfig);
        plugin = new MaintenanceVelocityPlugin(proxyServer, NOPLogger.NOP_LOGGER, tempDir, null);
        settings = new SettingsProxy(plugin);

        final Field settingsField = MaintenancePlugin.class.getDeclaredField("settings");
        settingsField.setAccessible(true);
        settingsField.set(plugin, settings);

        final Field settingsProxyField = MaintenanceProxyPlugin.class.getDeclaredField("settingsProxy");
        settingsProxyField.setAccessible(true);
        settingsProxyField.set(plugin, settings);

        final Config config = settings.getConfig();
        config.set("maintenance-enabled", false);
        config.set("active-mode", "default");
        config.set("fallback", "lobby");
        config.set("proxied-maintenance-servers", new LinkedHashMap<>());
        config.set("ping-message.enabled", true);
        config.set("ping-message.messages.default", List.of("Default maintenance MOTD"));
        config.set("ping-message.messages.global_mode", List.of("Global maintenance MOTD"));
        config.set("ping-message.messages.lobby_mode", List.of("Lobby maintenance MOTD"));
        config.set("ping-message.messages.smp_mode", List.of("SMP maintenance MOTD"));
        config.set("player-count-message.enabled", true);
        config.set("player-count-message.messages.default", "Default Maintenance");
        config.set("player-count-message.messages.global_mode", "Global Maintenance");
        config.set("player-count-message.messages.lobby_mode", "Lobby Maintenance");
        config.set("player-count-message.messages.smp_mode", "SMP Maintenance");
        config.set("player-list-hover-message.enabled", true);
        config.set("player-list-hover-message.messages.default", "Default Hover");
        config.set("player-list-hover-message.messages.smp_mode", "SMP Line 1<br>SMP Line 2");
        settings.saveConfig();
        settings.reloadConfigs();

        listener = new ProxyPingListener(plugin, settings);
    }

    @AfterAll
    void tearDownPlugin() throws Exception {
        final Field maintenanceField = MaintenanceProvider.class.getDeclaredField("maintenance");
        maintenanceField.setAccessible(true);
        maintenanceField.set(null, null);
    }

    @BeforeEach
    void setUp() {
        forcedHosts.clear();
        forcedHosts.put("lobby.example.com", List.of("lobby", "limbo"));
        forcedHosts.put("smp.example.com", List.of("smp", "lobby", "limbo"));

        registeredServers.clear();
        registerServer("lobby");
        registerServer("limbo");
        registerServer("smp");

        settings.setMaintenanceDirect(false, null);
        for (final String server : List.copyOf(settings.getMaintenanceServers())) {
            settings.removeMaintenanceServerDirect(server);
        }
    }

    @Test
    void secondaryServerInMaintenanceDoesNotAffectOtherForcedHost() {
        settings.addMaintenanceServerDirect("lobby", "lobby_mode");

        final ProxyPingEvent lobbyEvent = executePing("lobby.example.com");
        assertEquals("Lobby maintenance MOTD", plainText(lobbyEvent.getPing().getDescriptionComponent()));
        assertEquals("Lobby Maintenance", lobbyEvent.getPing().getVersion().getName());

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals(NORMAL_MOTD, plainText(smpEvent.getPing().getDescriptionComponent()));
        assertEquals(NORMAL_VERSION, smpEvent.getPing().getVersion().getName());
    }

    @Test
    void primaryServerInMaintenanceAffectsOnlyItsForcedHost() {
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("SMP maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
        assertEquals("SMP Maintenance", smpEvent.getPing().getVersion().getName());
        final List<ServerPing.SamplePlayer> samplePlayers = smpEvent.getPing().getPlayers().orElseThrow().getSample();
        assertEquals(2, samplePlayers.size());
        assertEquals("SMP Line 1", samplePlayers.get(0).getName());
        assertEquals("SMP Line 2", samplePlayers.get(1).getName());

        final ProxyPingEvent lobbyEvent = executePing("lobby.example.com");
        assertEquals(NORMAL_MOTD, plainText(lobbyEvent.getPing().getDescriptionComponent()));
        assertEquals(NORMAL_VERSION, lobbyEvent.getPing().getVersion().getName());
    }

    @Test
    void fallbackServerInForcedHostUnderMaintenanceDoesNotTriggerMaintenanceMotd() {
        settings.addMaintenanceServerDirect("limbo", "default");

        final ProxyPingEvent lobbyEvent = executePing("lobby.example.com");
        assertEquals(NORMAL_MOTD, plainText(lobbyEvent.getPing().getDescriptionComponent()));

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals(NORMAL_MOTD, plainText(smpEvent.getPing().getDescriptionComponent()));
    }

    @Test
    void allServersInMaintenanceUsePrimaryServerMode() {
        settings.addMaintenanceServerDirect("smp", "smp_mode");
        settings.addMaintenanceServerDirect("lobby", "lobby_mode");
        settings.addMaintenanceServerDirect("limbo", "default");

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("SMP maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
        assertEquals("SMP Maintenance", smpEvent.getPing().getVersion().getName());

        final ProxyPingEvent lobbyEvent = executePing("lobby.example.com");
        assertEquals("Lobby maintenance MOTD", plainText(lobbyEvent.getPing().getDescriptionComponent()));
        assertEquals("Lobby Maintenance", lobbyEvent.getPing().getVersion().getName());
    }

    @Test
    void globalMaintenanceAppliesToAllHostsWithGlobalMode() {
        settings.setMaintenanceDirect(true, "global_mode");
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("Global maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
        assertEquals("Global Maintenance", smpEvent.getPing().getVersion().getName());

        final ProxyPingEvent lobbyEvent = executePing("lobby.example.com");
        assertEquals("Global maintenance MOTD", plainText(lobbyEvent.getPing().getDescriptionComponent()));

        final ProxyPingEvent nonForcedEvent = executePing("play.example.com");
        assertEquals("Global maintenance MOTD", plainText(nonForcedEvent.getPing().getDescriptionComponent()));

        final ProxyPingEvent noHostEvent = executePing(null);
        assertEquals("Global maintenance MOTD", plainText(noHostEvent.getPing().getDescriptionComponent()));
    }

    @Test
    void configuredMaintenanceFallbackDoesNotSuppressForcedHostMotd() {
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        // Maintenance config fallback is "lobby" (which is not in maintenance),
        // yet smp.example.com must still display the maintenance MOTD for smp.
        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("SMP maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
        assertNotEquals(NORMAL_MOTD, plainText(smpEvent.getPing().getDescriptionComponent()));
    }

    @Test
    void caseInsensitiveAndTrailingDotVirtualHostMatchesForcedHost() {
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        assertEquals("SMP maintenance MOTD", plainText(executePing("SMP.Example.COM").getPing().getDescriptionComponent()));
        assertEquals("SMP maintenance MOTD", plainText(executePing("smp.example.com.").getPing().getDescriptionComponent()));
        assertEquals("SMP maintenance MOTD", plainText(executePing("SMP.Example.COM.").getPing().getDescriptionComponent()));

        forcedHosts.put("Mixed.Example.COM", List.of("lobby", "limbo"));
        settings.addMaintenanceServerDirect("lobby", "lobby_mode");
        assertEquals("Lobby maintenance MOTD", plainText(executePing("mixed.example.com").getPing().getDescriptionComponent()));
    }

    @Test
    void registeredServerNameCasingIsResolvedForPrimaryTarget() {
        registeredServers.clear();
        registerServer("SMP");
        registerServer("lobby");
        settings.addMaintenanceServerDirect("SMP", "smp_mode");

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("SMP maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
    }

    @Test
    void unregisteredPrimaryTargetStillMatchesMaintenanceServers() {
        registeredServers.remove("smp");
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        final ProxyPingEvent smpEvent = executePing("smp.example.com");
        assertEquals("SMP maintenance MOTD", plainText(smpEvent.getPing().getDescriptionComponent()));
    }

    @Test
    void nonForcedHostMissingVirtualHostAndEmptyTargetListKeepNormalMotd() {
        forcedHosts.put("empty.example.com", Collections.emptyList());
        settings.addMaintenanceServerDirect("lobby", "lobby_mode");
        settings.addMaintenanceServerDirect("smp", "smp_mode");

        assertEquals(NORMAL_MOTD, plainText(executePing("play.example.com").getPing().getDescriptionComponent()));
        assertEquals(NORMAL_MOTD, plainText(executePing(null).getPing().getDescriptionComponent()));
        assertEquals(NORMAL_MOTD, plainText(executePing("empty.example.com").getPing().getDescriptionComponent()));
    }

    private ProxyPingEvent executePing(final String host) {
        final InetSocketAddress virtualHost = host == null ? null : InetSocketAddress.createUnresolved(host, 25565);
        final InboundConnection connection = createInboundConnection(virtualHost);
        final ServerPing initialPing = ServerPing.builder()
                .version(new ServerPing.Version(769, NORMAL_VERSION))
                .onlinePlayers(5)
                .maximumPlayers(100)
                .description(Component.text(NORMAL_MOTD))
                .build();
        final ProxyPingEvent event = new ProxyPingEvent(connection, initialPing);
        listener.execute(event);
        return event;
    }

    private void registerServer(final String name) {
        final ServerInfo serverInfo = new ServerInfo(name, InetSocketAddress.createUnresolved("127.0.0.1", 25565));
        final RegisteredServer server = (RegisteredServer) Proxy.newProxyInstance(
                RegisteredServer.class.getClassLoader(),
                new Class<?>[]{RegisteredServer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getServerInfo" -> serverInfo;
                    case "getPlayersConnected" -> Collections.emptyList();
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
        registeredServers.put(name.toLowerCase(Locale.US), server);
    }

    private ProxyConfig createProxyConfig() {
        return (ProxyConfig) Proxy.newProxyInstance(
                ProxyConfig.class.getClassLoader(),
                new Class<?>[]{ProxyConfig.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getForcedHosts" -> forcedHosts;
                    case "getShowMaxPlayers" -> 100;
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
    }

    private ProxyServer createProxyServer(final ProxyConfig proxyConfig) {
        return (ProxyServer) Proxy.newProxyInstance(
                ProxyServer.class.getClassLoader(),
                new Class<?>[]{ProxyServer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getConfiguration" -> proxyConfig;
                    case "getServer" -> Optional.ofNullable(registeredServers.get(((String) args[0]).toLowerCase(Locale.US)));
                    case "getAllServers" -> registeredServers.values();
                    case "getPlayerCount" -> 0;
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
    }

    private InboundConnection createInboundConnection(final InetSocketAddress virtualHost) {
        return (InboundConnection) Proxy.newProxyInstance(
                InboundConnection.class.getClassLoader(),
                new Class<?>[]{InboundConnection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getVirtualHost" -> Optional.ofNullable(virtualHost);
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
    }

    private static String plainText(final Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
