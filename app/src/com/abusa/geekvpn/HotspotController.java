package com.abusa.geekvpn;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class HotspotController {

    static final String READY = "READY";
    static final String VPN_MISSING = "VPN_NOT_READY";

    private static final String WORK_DIR = "/data/local/tmp/geektun";
    private static final String CORE_BIN = WORK_DIR + "/sing-box";
    private static final String CORE_CONFIG = WORK_DIR + "/core.json";
    private static final String CORE_LOG = WORK_DIR + "/core.log";
    private static final String FIREWALL_TAG = "geektun";
    private static final String TUN_DEVICE = "sbt";
    private static final int RULE_PRIORITY = 1100;
    private static final int ROUTE_TABLE = 777;
    private static final int WAIT_STEPS = 24;
    private static final int VPN_WAIT_STEPS = 12;

    private static final String SHELL_HEADER =
            "export PATH=/system/bin:/vendor/bin:/system/xbin:$PATH";

    private static final String CORE_CONFIG_JSON = "{"
            + "\"log\":{\"level\":\"warn\",\"timestamp\":true},"
            + "\"dns\":{\"servers\":["
            + "{\"tag\":\"dns\",\"type\":\"udp\",\"server\":\"8.8.8.8\",\"detour\":\"out\"},"
            + "{\"tag\":\"local\",\"type\":\"local\"}],\"final\":\"dns\"},"
            + "\"inbounds\":[{\"type\":\"tun\",\"tag\":\"tun-in\",\"interface_name\":\"" + TUN_DEVICE + "\","
            + "\"address\":[\"172.19.0.1/30\"],\"mtu\":1500,"
            + "\"auto_route\":false,\"strict_route\":false,\"stack\":\"mixed\"}],"
            + "\"outbounds\":[{\"type\":\"direct\",\"tag\":\"out\"}],"
            + "\"route\":{\"rules\":[{\"action\":\"sniff\"},{\"protocol\":\"dns\",\"action\":\"hijack-dns\"}],"
            + "\"final\":\"out\"}}";

    static final class State {
        final String vpnInterface;
        final String apInterface;

        State(String vpnInterface, String apInterface) {
            this.vpnInterface = vpnInterface;
            this.apInterface = apInterface;
        }

        boolean hasVpn() {
            return !vpnInterface.isEmpty();
        }

        boolean hasHotspot() {
            return !apInterface.isEmpty();
        }
    }

    private final RootShell shell;

    HotspotController(RootShell shell) {
        this.shell = shell;
    }

    State poll() {
        String output = shell.run(
                "vpn=$(ip -o link show 2>/dev/null | grep -oE 'tun[0-9]+' | head -1)\n"
                + "ap=$(dumpsys wifi 2>/dev/null | grep -o 'mApInterfaceName: [a-zA-Z0-9_]*'"
                + " | head -1 | awk '{print $2}')\n"
                + "echo \"vpn=$vpn\"\n"
                + "echo \"ap=$ap\"\n");
        String vpn = readValue(output, "vpn=");
        String ap = readValue(output, "ap=");
        if (!vpn.matches("tun\\d+")) {
            vpn = "";
        }
        if ("null".equals(ap)) {
            ap = "";
        }
        return new State(vpn, ap);
    }

    String start(String ssid, String password, boolean useVpn, boolean useTtl) {
        StringBuilder script = new StringBuilder(SHELL_HEADER).append('\n');
        script.append("ap=\"\"\n");
        script.append(startHotspotCommand(ssid, password, false));
        script.append(waitForHotspot());
        script.append("if [ -z \"$ap\" ]; then\n");
        script.append(startHotspotCommand(ssid, password, true));
        script.append(waitForHotspot());
        script.append("fi\n");
        script.append("if [ -z \"$ap\" ]; then echo 'Hotspot did not start'; exit 2; fi\n");
        script.append("net=$(ip -4 route | grep \"dev $ap \" | grep -v default"
                + " | awk '{print $1}' | head -1)\n");
        script.append("echo \"AP iface: $ap  net: $net\"\n");
        script.append("ip rule del pref " + RULE_PRIORITY + " 2>/dev/null\n");
        script.append("ip route flush table " + ROUTE_TABLE + " 2>/dev/null\n");
        script.append(removeFirewallRules());
        script.append("pkill -f " + CORE_BIN + " 2>/dev/null\n");
        if (useVpn) {
            script.append(attachVpn());
        } else if (useTtl) {
            script.append(startTtlProxy());
        } else {
            script.append("echo \"mode: plain hotspot\"\n");
        }
        script.append("echo ").append(READY).append('\n');
        return shell.run(script.toString());
    }

    String stop() {
        String script = SHELL_HEADER + "\n"
                + "pkill -f " + CORE_BIN + " 2>/dev/null\n"
                + "sleep 1\n"
                + removeFirewallRules()
                + "ip rule del pref " + RULE_PRIORITY + " 2>/dev/null\n"
                + "ip route flush table " + ROUTE_TABLE + " 2>/dev/null\n"
                + "cmd wifi stop-softap\n"
                + "echo STOPPED\n";
        return shell.run(script);
    }

    void installCore(InputStream asset, File filesDir) throws IOException {
        File staged = new File(filesDir, "sing-box");
        if (!staged.exists() || staged.length() < 1_000_000) {
            try (InputStream input = asset; FileOutputStream output = new FileOutputStream(staged)) {
                byte[] buffer = new byte[1 << 16];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
            }
        }
        String installedSize = shell.run("stat -c %s " + CORE_BIN + " 2>/dev/null").trim();
        if (!installedSize.equals(Long.toString(staged.length()))) {
            shell.run("mkdir -p " + WORK_DIR + "; cp " + staged.getAbsolutePath()
                    + " " + CORE_BIN + "; chmod 755 " + CORE_BIN);
        }
    }

    private String startHotspotCommand(String ssid, String password, boolean force24GHz) {
        String band = force24GHz ? " -b 2" : "";
        return "cmd wifi stop-softap >/dev/null 2>&1\n"
                + "cmd wifi start-softap " + quote(ssid) + " wpa2 " + quote(password)
                + band + " >/dev/null 2>&1\n";
    }

    private String waitForHotspot() {
        return "i=0\n"
                + "while [ $i -lt " + WAIT_STEPS + " ]; do\n"
                + "  ap=$(dumpsys wifi 2>/dev/null | grep -o 'mApInterfaceName: [a-zA-Z0-9_]*'"
                + " | head -1 | awk '{print $2}')\n"
                + "  [ -n \"$ap\" ] && [ \"$ap\" != \"null\" ] && ip link show \"$ap\" >/dev/null 2>&1 && break\n"
                + "  ap=\"\"; sleep 0.5; i=$((i+1))\n"
                + "done\n";
    }

    private String attachVpn() {
        return "vpn=\"\"; i=0\n"
                + "while [ $i -lt " + VPN_WAIT_STEPS + " ]; do\n"
                + "  vpn=$(ip -o link show 2>/dev/null | grep -oE 'tun[0-9]+' | head -1)\n"
                + "  [ -n \"$vpn\" ] && break\n"
                + "  sleep 0.4; i=$((i+1))\n"
                + "done\n"
                + "if [ -z \"$vpn\" ]; then cmd wifi stop-softap >/dev/null 2>&1;"
                + " echo " + VPN_MISSING + "; exit 5; fi\n"
                + "sysctl -w net.ipv4.ip_forward=1 >/dev/null 2>&1\n"
                + removeFirewallRules()
                + "iptables -I tetherctrl_FORWARD 1 -i $ap -o $vpn -j ACCEPT"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "iptables -I tetherctrl_FORWARD 1 -i $vpn -o $ap -j ACCEPT"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "ip6tables -I tetherctrl_FORWARD 1 -i $ap -j DROP"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "ip rule add pref " + RULE_PRIORITY + " from $net lookup " + ROUTE_TABLE + "\n"
                + "ip route add default dev $vpn table " + ROUTE_TABLE + "\n"
                + "ip route add blackhole default table " + ROUTE_TABLE + " metric 1000\n"
                + "ip route add $net dev $ap table " + ROUTE_TABLE + "\n"
                + "echo \"mode: active VPN $vpn\"\n";
    }

    private String startTtlProxy() {
        return "mkdir -p " + WORK_DIR + "\n"
                + "cat > " + CORE_CONFIG + " <<'JSON'\n"
                + CORE_CONFIG_JSON + "\nJSON\n"
                + "ENABLE_DEPRECATED_MISSING_DOMAIN_RESOLVER=true nohup " + CORE_BIN
                + " run -c " + CORE_CONFIG + " > " + CORE_LOG + " 2>&1 &\n"
                + "sleep 3\n"
                + "if ! ip link show " + TUN_DEVICE + " >/dev/null 2>&1; then"
                + " echo 'TTL core did not start'; tail -5 " + CORE_LOG
                + "; cmd wifi stop-softap; exit 3; fi\n"
                + "sysctl -w net.ipv4.ip_forward=1 >/dev/null 2>&1\n"
                + removeFirewallRules()
                + "iptables -I tetherctrl_FORWARD 1 -i $ap -o " + TUN_DEVICE + " -j ACCEPT"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "iptables -I tetherctrl_FORWARD 1 -i " + TUN_DEVICE + " -o $ap -j ACCEPT"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "ip6tables -I tetherctrl_FORWARD 1 -i $ap -j DROP"
                + " -m comment --comment " + FIREWALL_TAG + "\n"
                + "ip rule add pref " + RULE_PRIORITY + " from $net lookup " + ROUTE_TABLE + "\n"
                + "ip route add default dev " + TUN_DEVICE + " table " + ROUTE_TABLE + "\n"
                + "ip route add blackhole default table " + ROUTE_TABLE + " metric 1000\n"
                + "ip route add $net dev $ap table " + ROUTE_TABLE + "\n"
                + "iptables -t nat -A PREROUTING -i $ap -p udp --dport 53 -j DNAT"
                + " --to-destination 172.19.0.2:53\n"
                + "iptables -t nat -A PREROUTING -i $ap -p tcp --dport 53 -j DNAT"
                + " --to-destination 172.19.0.2:53\n"
                + "echo \"mode: TTL 64 without VPN\"\n";
    }

    private String removeFirewallRules() {
        return "iptables -S tetherctrl_FORWARD 2>/dev/null | grep " + FIREWALL_TAG
                + " | sed 's/^-A/-D/' | while read rule; do iptables $rule >/dev/null 2>&1; done\n"
                + "ip6tables -S tetherctrl_FORWARD 2>/dev/null | grep " + FIREWALL_TAG
                + " | sed 's/^-A/-D/' | while read rule; do ip6tables $rule >/dev/null 2>&1; done\n";
    }

    private static String readValue(String output, String prefix) {
        for (String line : output.split("\n")) {
            if (line.startsWith(prefix)) {
                return line.substring(prefix.length()).trim();
            }
        }
        return "";
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
