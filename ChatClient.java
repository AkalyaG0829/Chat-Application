import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Scanner;
import java.util.Map;
import java.util.HashMap;
import java.util.Arrays;
import java.io.FileOutputStream;

public class ChatClient {
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private String username;
    private Map<String, IncomingFile> incoming = new HashMap<>();

    public ChatClient(String host, int port) throws IOException {
        socket = new Socket(host, port);
        in = new DataInputStream(socket.getInputStream());
        out = new DataOutputStream(socket.getOutputStream());
    }

    public void start(String username) throws IOException {
        this.username = username;
        try (Scanner prompt = new Scanner(System.in)) {
            while (true) {
                writeFrame(out, "LOGIN|" + this.username);
                String resp = readFrame(in);
                if (resp == null) throw new IOException("Server closed connection");
                System.out.println(resp);
                if (!resp.startsWith("ERROR|")) break;
                System.out.print("Choose another username (or type /quit): ");
                String next = prompt.nextLine().trim();
                if (next.equalsIgnoreCase("/quit")) {
                    socket.close();
                    return;
                }
                if (!next.isEmpty()) this.username = next;
            }
        }

        Thread reader = new Thread(() -> {
            try {
                String line;
                while (true) {
                    try { line = readFrame(in); } catch (EOFException eof) { break; }
                    if (line == null) break;
                    handleServerLine(line);
                }
            } catch (IOException ignored) {}
        });
        reader.setDaemon(true);
        reader.start();

        try (Scanner sc = new Scanner(System.in)) {
            while (true) {
                String input = sc.nextLine();
                if (input.startsWith("/quit")) break;
                if (input.startsWith("/pm ")) {
                    // /pm username message
                    String[] p = input.split(" ", 3);
                    if (p.length >= 3) writeFrame(out, "MSG|" + p[1] + "|" + p[2]);
                    else System.out.println("Usage: /pm username message");
                } else if (input.startsWith("/file ")) {
                    // /file recipient path
                    String[] p = input.split(" ", 3);
                    if (p.length >= 3) sendFile(p[1], p[2]);
                    else System.out.println("Usage: /file recipient path");
                } else {
                    writeFrame(out, "MSG|ALL|" + input);
                }
            }
        }
        socket.close();
    }

    private void handleServerLine(String line) {
        if (line.startsWith("MSG|")) {
            String[] parts = line.split("\\|", 4);
            if (parts.length >= 4) System.out.println("[" + parts[1] + "] " + parts[3]);
        } else if (line.startsWith("FILE_START|")) {
            String[] p = line.split("\\|", 6);
            if (p.length >= 6) {
                String from = p[1];
                String fileId = p[3];
                String filename = p[4];
                int total = Integer.parseInt(p[5]);
                incoming.put(fileId, new IncomingFile(filename, total, from));
                System.out.println("Incoming file " + filename + " from " + from + " (" + total + " chunks)");
            }
        } else if (line.startsWith("FILE_CHUNK|")) {
            String[] p = line.split("\\|", 6);
            if (p.length >= 6) {
                String fileId = p[3];
                int seq = Integer.parseInt(p[4]);
                String b64 = p[5];
                IncomingFile inf = incoming.get(fileId);
                if (inf != null) {
                    byte[] chunk = Base64.getDecoder().decode(b64);
                    inf.chunks[seq] = chunk;
                    inf.received++;
                }
            }
        } else if (line.startsWith("FILE_END|")) {
            String[] p = line.split("\\|", 4);
            if (p.length >= 4) {
                String fileId = p[3];
                IncomingFile inf = incoming.remove(fileId);
                if (inf != null) {
                    try {
                        File outFile = new File("received_" + inf.filename);
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            for (int i = 0; i < inf.total; i++) {
                                byte[] c = inf.chunks[i];
                                if (c != null) fos.write(c);
                            }
                        }
                        System.out.println("Saved incoming file to " + outFile.getAbsolutePath());
                    } catch (IOException e) {
                        System.out.println("Failed to write incoming file: " + e.getMessage());
                    }
                }
            }
        } else if (line.startsWith("FILE|")) {
            String[] parts = line.split("\\|", 5);
            if (parts.length >= 5) {
                String from = parts[1];
                String filename = parts[3];
                String b64 = parts[4];
                try {
                    byte[] data = Base64.getDecoder().decode(b64);
                    File outFile = new File("received_" + filename);
                    Files.write(outFile.toPath(), data);
                    System.out.println("[FILE] from " + from + " saved to " + outFile.getAbsolutePath());
                } catch (IOException e) {
                    System.out.println("Failed to save incoming file: " + e.getMessage());
                }
            }
        } else if (line.startsWith("ERROR|")) {
            System.out.println("Server: " + line.substring(6));
        } else if (line.startsWith("OK|")) {
            System.out.println(line.substring(3));
        } else {
            System.out.println(line);
        }
    }

    private void sendFile(String recipient, String path) {
        try {
            File f = new File(path);
            if (!f.exists()) { System.out.println("File not found: " + path); return; }
            byte[] data = Files.readAllBytes(f.toPath());
            final int CHUNK = 64 * 1024;
            int total = (data.length + CHUNK - 1) / CHUNK;
            String fileId = System.currentTimeMillis() + "_" + username;
            writeFrame(out, "FILE_START|" + recipient + "|" + fileId + "|" + f.getName() + "|" + total);
            for (int i = 0; i < total; i++) {
                int off = i * CHUNK;
                int len = Math.min(CHUNK, data.length - off);
                byte[] chunk = Arrays.copyOfRange(data, off, off + len);
                String b64 = Base64.getEncoder().encodeToString(chunk);
                writeFrame(out, "FILE_CHUNK|" + recipient + "|" + fileId + "|" + i + "|" + b64);
            }
            writeFrame(out, "FILE_END|" + recipient + "|" + fileId);
            System.out.println("Sent file " + f.getName() + " to " + recipient + " (" + total + " chunks)");
        } catch (IOException e) {
            System.out.println("Failed to send file: " + e.getMessage());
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

    public static void main(String[] args) throws Exception {
        String host = args.length >= 1 ? args[0] : "localhost";
        int port = args.length >= 2 ? Integer.parseInt(args[1]) : 12345;
        ChatClient client = new ChatClient(host, port);
        try (Scanner sc = new Scanner(System.in)) {
            System.out.print("Username: ");
            String username = sc.nextLine().trim();
            client.start(username);
        }
    }

    private static class IncomingFile {
        String filename;
        int total;
        byte[][] chunks;
        int received = 0;
        String from;

        IncomingFile(String filename, int total, String from) {
            this.filename = filename;
            this.total = total;
            this.chunks = new byte[total][];
            this.from = from;
        }
    }
}
