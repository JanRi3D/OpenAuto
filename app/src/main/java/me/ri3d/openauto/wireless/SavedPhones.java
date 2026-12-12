package me.ri3d.openauto.wireless;

public final class SavedPhones {
    private SavedPhones() {}

    public static final class Phone {
        public final String host;
        public final int port;
        Phone(String host, int port) { this.host = host; this.port = port; }
        @Override public String toString() { return ManualAddress.endpoint(host, port); }
    }

    public static Phone[] read(String saved) {
        java.util.ArrayList<Phone> phones = new java.util.ArrayList<>();
        for (String endpoint : saved.split(",")) {
            int split = endpoint.lastIndexOf('|');
            if (split <= 0) continue;
            String host = endpoint.substring(0, split);
            int port = ManualAddress.port(endpoint.substring(split + 1));
            if (port > 0 && ManualAddress.validHost(host)) phones.add(new Phone(host, port));
            if (phones.size() == 6) break;
        }
        return phones.toArray(new Phone[0]);
    }

    public static String remember(String saved, String host, int port) {
        StringBuilder next = new StringBuilder(host).append('|').append(port);
        int count = 1;
        for (Phone p : read(saved)) {
            if (host.equalsIgnoreCase(p.host) && port == p.port) continue;
            next.append(',').append(p.host).append('|').append(p.port);
            if (++count == 6) break;
        }
        return next.toString();
    }
}
