import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

public class ChatBot {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.out.println("Usage: java ChatBot <host> <port> <username> <message>");
            return;
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        String username = args[2];
        String message = args[3];

        try (Socket socket = new Socket(host, port)) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            socket.setSoTimeout(5000);

            writeFrame(out, "LOGIN|" + username);
            String resp = readFrame(in);
            System.out.println(username + " got: " + resp);

            writeFrame(out, "MSG|ALL|" + message);
            // read broadcasts for a short while
            long end = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < end) {
                try {
                    String line = readFrame(in);
                    if (line == null) break;
                    System.out.println(username + " recv: " + line);
                } catch (SocketTimeoutException ste) {
                    // ignore and continue until end
                }
            }
        }
    }

    private static String readFrame(DataInputStream in) throws IOException {
        int len = in.readInt();
        byte[] buf = new byte[len];
        in.readFully(buf);
        return new String(buf, StandardCharsets.UTF_8);
    }

    private static void writeFrame(DataOutputStream out, String msg) throws IOException {
        byte[] buf = msg.getBytes(StandardCharsets.UTF_8);
        out.writeInt(buf.length);
        out.write(buf);
        out.flush();
    }
}
