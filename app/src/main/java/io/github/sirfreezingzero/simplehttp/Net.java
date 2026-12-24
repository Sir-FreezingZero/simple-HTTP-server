package io.github.sirfreezingzero.simplehttp;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        return isWifi(a.iface) ? 0 : isHotspot(a.iface) ? 1 : a.iface.startsWith("eth") ? 2 : a.iface.matches("(usb|rndis|ncm).*") ? 3 : 4;
    }

    /** Interfaces Android says carry mobile data. Names alone can't be trusted: every maker picks its own. */
    @SuppressWarnings("deprecation") // the replacement only reports networks over time, not now
    private static Set<String> mobile(Context c) {
        Set<String> out = new HashSet<>();
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities can = cm.getNetworkCapabilities(n);
            LinkProperties lp = cm.getLinkProperties(n);
            if (can != null && lp != null && can.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && !can.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) out.add(lp.getInterfaceName());
        }
        return out;
    }

    static List<Address> list(Context c) {
        List<Address> out = new ArrayList<>();
        Set<String> mobile = mobile(c);
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || mobile.contains(n.getName()) || n.getName().matches("(radio|rmnet|r_rmnet|ccmni|pdp|v4-|clat|wwan|dummy|seth|ccinet).*")) continue;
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

    /** The chosen interface, or the best guess. Never guesses a VPN or an unknown kind. Null if there is none. */
    static Address pick(Context c, String iface) {
        for (Address a : list(c)) if (iface.isEmpty() ? rank(a) < 4 : a.iface.equals(iface)) return a;
        return null;
    }

    static boolean has(Context c, Address want) {
        for (Address a : list(c)) if (a.iface.equals(want.iface) && a.ip.equals(want.ip)) return true;
        return false;
    }
}
