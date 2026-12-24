package io.github.sirfreezingzero.simplehttp;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The phone's own addresses, without mobile data. */
final class Net {
    static final class Address {
        final String iface;
        final InetAddress ip;

        Address(String iface, InetAddress ip) {
            this.iface = iface;
            this.ip = ip;
        }

        String label() {
            String kind = isWifi(iface) ? "Wi-Fi" : isHotspot(iface) ? "Hotspot" : iface.startsWith("eth") ? "Ethernet"
                    : iface.matches("(usb|rndis|ncm).*") ? "USB" : iface.matches("(tun|tap|wg|ppp).*") ? "VPN" : iface;
            return kind + "  " + ip.getHostAddress();
        }
    }

    private Net() {}

    private static boolean isWifi(String n) {
        return n.startsWith("wlan");
    }

    private static boolean isHotspot(String n) {
        return n.matches("(ap|swlan|softap|wifi_ap|p2p).*");
    }

    private static int rank(Address a) {
        return isWifi(a.iface) ? 0 : isHotspot(a.iface) ? 1 : a.iface.startsWith("eth") ? 2 : a.iface.matches("(tun|tap|wg|ppp).*") ? 4 : 3;
    }

    static List<Address> list() {
        List<Address> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.getName().matches("(rmnet|r_rmnet|ccmni|pdp|v4-|clat|wwan|dummy|seth|ccinet).*")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) out.add(new Address(n.getName(), a));
                }
            }
        } catch (SocketException | RuntimeException e) {
            // no networks to offer
        }
        out.sort((a, b) -> rank(a) - rank(b));
        return out;
    }

    /** The chosen interface, or the best guess. Never guesses a VPN. Null if there is none. */
    static Address pick(String iface) {
        for (Address a : list()) if (iface.isEmpty() ? rank(a) < 4 : a.iface.equals(iface)) return a;
        return null;
    }

    static boolean has(Address want) {
        for (Address a : list()) if (a.iface.equals(want.iface) && a.ip.equals(want.ip)) return true;
        return false;
    }
}
