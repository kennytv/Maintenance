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

import com.velocitypowered.api.event.EventHandler;
import com.velocitypowered.api.event.proxy.ProxyPingEvent;
import com.velocitypowered.api.proxy.server.ServerPing;
import eu.kennytv.maintenance.core.proxy.SettingsProxy;
import eu.kennytv.maintenance.velocity.MaintenanceVelocityPlugin;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

public final class ProxyPingListener implements EventHandler<ProxyPingEvent> {
    private static final UUID ZERO_UUID = new UUID(0, 0);
    private final MaintenanceVelocityPlugin plugin;
    private final SettingsProxy settings;

    public ProxyPingListener(final MaintenanceVelocityPlugin plugin, final SettingsProxy settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    @Override
    public void execute(final ProxyPingEvent event) {
        final String pingMode;
        if (settings.isMaintenance()) {
            pingMode = settings.activeMode();
        } else {
            final String maintenanceServer = findMaintenanceForcedHostServer(event);
            if (maintenanceServer == null) {
                return;
            }
            pingMode = settings.activeMode(maintenanceServer);
        }

        final ServerPing ping = event.getPing();
        final ServerPing.Builder builder = ping.asBuilder();
        if (settings.hasCustomPlayerCountMessage()) {
            builder.version(new ServerPing.Version(1, settings.getLegacyParsedPlayerCountMessage(pingMode)));
        }

        if (settings.hasCustomPlayerCountHoverMessage()) {
            final String[] lines = settings.getLegacyParsedPlayerCountHoverLines(pingMode);
            final ServerPing.SamplePlayer[] samplePlayers = new ServerPing.SamplePlayer[lines.length];
            for (int i = 0; i < lines.length; i++) {
                samplePlayers[i] = new ServerPing.SamplePlayer(lines[i], ZERO_UUID);
            }
            builder.clearSamplePlayers(); // samplePlayers adds
            builder.samplePlayers(samplePlayers);
        }

        if (settings.isEnablePingMessages()) {
            builder.description(settings.getRandomPingMessage(pingMode));
        }

        if (settings.hasCustomIcon() && plugin.getFavicon() != null) {
            builder.favicon(plugin.getFavicon());
        }

        event.setPing(builder.build());
    }

    private @Nullable String findMaintenanceForcedHostServer(final ProxyPingEvent event) {
        final Map<String, List<String>> forcedHosts = plugin.getServer().getConfiguration().getForcedHosts();
        if (forcedHosts == null || forcedHosts.isEmpty()) {
            return null;
        }

        final Optional<InetSocketAddress> virtualHost = event.getConnection().getVirtualHost();
        if (virtualHost.isEmpty()) {
            return null;
        }

        final String host = stripTrailingDot(virtualHost.get().getHostString().toLowerCase(Locale.ROOT));
        final List<String> forcedHostTargets = getForcedHostTargets(forcedHosts, host);
        if (forcedHostTargets == null || forcedHostTargets.isEmpty()) {
            return null;
        }

        final String primaryTarget = forcedHostTargets.get(0);
        if (primaryTarget == null) {
            return null;
        }

        final String serverName = plugin.getServer().getServer(primaryTarget)
                .map(server -> server.getServerInfo().getName())
                .orElse(primaryTarget);
        return settings.isMaintenance(serverName) ? serverName : null;
    }

    private @Nullable List<String> getForcedHostTargets(final Map<String, List<String>> forcedHosts, final String normalizedHost) {
        final List<String> targets = forcedHosts.get(normalizedHost);
        if (targets != null) {
            return targets;
        }

        for (final Map.Entry<String, List<String>> entry : forcedHosts.entrySet()) {
            final String key = entry.getKey();
            if (key != null && stripTrailingDot(key).equalsIgnoreCase(normalizedHost)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String stripTrailingDot(final String host) {
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }
}
