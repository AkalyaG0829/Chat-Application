import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;

public class ChatServer {
    static ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();

    public static void main(String[] args) throws IOException {
        int port = args.length >= 1 ? Integer.parseInt(args[0]) : 12345;
        ServerSocket serverSocket = new ServerSocket(port);
        System.out.println("ChatServer listening on port " + port);

        while (true) {
            Socket socket = serverSocket.accept();
            new ClientHandler(socket).start();
        }
    }

    static void broadcast(String from, String message) {
        String out = "MSG|" + from + "|ALL|" + message;
        clients.values().forEach(h -> h.sendRaw(out));
    }

    static void sendPrivate(String from, String to, String message) {
        ClientHandler dest = clients.get(to);
        if (dest != null) {
            dest.sendRaw("MSG|" + from + "|" + to + "|" + message);
        }
    }

    static void forwardFile(String from, String to, String filename, String base64data) {
        if ("ALL".equalsIgnoreCase(to)) {
            String out = "FILE|" + from + "|ALL|" + filename + "|" + base64data;
            clients.values().forEach(h -> h.sendRaw(out));
        } else {
            ClientHandler dest = clients.get(to);
            if (dest != null) {
                dest.sendRaw("FILE|" + from + "|" + to + "|" + filename + "|" + base64data);
            }
        }
    }

    static void addClient(String username, ClientHandler handler) {
        clients.put(username, handler);
        broadcast("Server", username + " has joined");
    }

    static void removeClient(String username) {
        if (username != null) {
            clients.remove(username);
            broadcast("Server", username + " has left");
        }
    }
}

class ClientHandler extends Thread {
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private String username;

    ClientHandler(Socket socket) {
        this.socket = socket;
    }

    public void sendRaw(String s) {
        try {
            writeFrame(out, s);
        } catch (IOException e) {
        }
    }

    @Override
    public void run() {
        try {
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(socket.getOutputStream());

            // Expect LOGIN|username as first framed message
            String line = readFrame(in);
            if (line == null) return;
            String[] parts = line.split("\\|", 2);
            if (parts.length < 2 || !"LOGIN".equalsIgnoreCase(parts[0])) {
                writeFrame(out, "ERROR|Must login first with: LOGIN|yourname");
                socket.close();
                return;
            }

            username = parts[1].trim();
            if (username.isEmpty() || ChatServer.clients.containsKey(username)) {
                writeFrame(out, "ERROR|Invalid or duplicate username");
                socket.close();
                return;
            }

            ChatServer.addClient(username, this);
            writeFrame(out, "OK|Welcome " + username);

            while (true) {
                try {
                    line = readFrame(in);
                } catch (EOFException eof) { break; }
                if (line == null) break;
                handleLine(line);
            }

        } catch (IOException e) {
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
            ChatServer.removeClient(username);
        }
    }

    private void handleLine(String line) {
        // Commands:
        // MSG|recipient|message  (clients should send: MSG|ALL|message or MSG|recipient|message)
        // FILE|recipient|filename|base64data (clients send: FILE|recipient|filename|data)
        String[] parts = line.split("\\|", 5);
        if (parts.length == 0) return;

        String cmd = parts[0];
        try {
            if ("MSG".equalsIgnoreCase(cmd) && parts.length >= 3) {
                String recipient = parts[1];
                String message = parts.length >= 3 ? parts[2] : "";
                if ("ALL".equalsIgnoreCase(recipient)) {
                    ChatServer.broadcast(username, message);
                } else {
                    ChatServer.sendPrivate(username, recipient, message);
                }
            } else if ("FILE".equalsIgnoreCase(cmd) && parts.length >= 4) {
                String recipient = parts[1];
                String filename = parts[2];
                String base64 = parts.length >= 4 ? parts[3] : "";
                if (parts.length == 5) base64 = parts[4];
                ChatServer.forwardFile(username, recipient, filename, base64);
            } else if ("FILE_START".equalsIgnoreCase(cmd) && parts.length >= 5) {
                // FILE_START|recipient|fileId|filename|totalChunks
                String recipient = parts[1];
                String fileId = parts[2];
                String filename = parts[3];
                String total = parts[4];
                if ("ALL".equalsIgnoreCase(recipient)) {
                    String outMsg = "FILE_START|" + username + "|ALL|" + fileId + "|" + filename + "|" + total;
                    ChatServer.clients.values().forEach(h -> h.sendRaw(outMsg));
                } else {
                    ClientHandler dest = ChatServer.clients.get(recipient);
                    if (dest != null) dest.sendRaw("FILE_START|" + username + "|" + recipient + "|" + fileId + "|" + filename + "|" + total);
                }
            } else if ("FILE_CHUNK".equalsIgnoreCase(cmd) && parts.length >= 5) {
                // FILE_CHUNK|recipient|fileId|seq|base64chunk
                String recipient = parts[1];
                String fileId = parts[2];
                String seq = parts[3];
                String b64 = parts[4];
                if ("ALL".equalsIgnoreCase(recipient)) {
                    String outMsg = "FILE_CHUNK|" + username + "|ALL|" + fileId + "|" + seq + "|" + b64;
                    ChatServer.clients.values().forEach(h -> h.sendRaw(outMsg));
                } else {
                    ClientHandler dest = ChatServer.clients.get(recipient);
                    if (dest != null) dest.sendRaw("FILE_CHUNK|" + username + "|" + recipient + "|" + fileId + "|" + seq + "|" + b64);
                }
            } else if ("FILE_END".equalsIgnoreCase(cmd) && parts.length >= 3) {
                // FILE_END|recipient|fileId
                String recipient = parts[1];
                String fileId = parts[2];
                if ("ALL".equalsIgnoreCase(recipient)) {
                    String outMsg = "FILE_END|" + username + "|ALL|" + fileId;
                    ChatServer.clients.values().forEach(h -> h.sendRaw(outMsg));
                } else {
                    ClientHandler dest = ChatServer.clients.get(recipient);
                    if (dest != null) dest.sendRaw("FILE_END|" + username + "|" + recipient + "|" + fileId);
                }
            } else {
                writeFrame(out, "ERROR|Unknown command");
            }
        } catch (Exception ex) {
            try { writeFrame(out, "ERROR|" + ex.getMessage()); } catch (IOException ignored) {}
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
