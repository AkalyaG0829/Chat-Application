import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;

public class ChatFileBot {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.out.println("Usage: java ChatFileBot <host> <port> <username> <mode> [recipient] [filepath]");
            System.out.println("mode: recv | send");
            return;
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        String username = args[2];
        String mode = args[3];

        try (Socket socket = new Socket(host, port)) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());

            writeFrame(out, "LOGIN|" + username);
            String resp = readFrame(in);
            System.out.println(username + " login response: " + resp);

            if (mode.equalsIgnoreCase("recv")) {
                System.out.println(username + " listening for files...");
                while (true) {
                    String line = readFrame(in);
                    if (line == null) break;
                    if (line.startsWith("FILE_START|")) {
                        String[] p = line.split("\\|", 6);
                        String from = p[1];
                        String fileId = p[3];
                        String filename = p[4];
                        int total = Integer.parseInt(p[5]);
                        byte[][] chunks = new byte[total][];
                        int received = 0;
                        while (received < total) {
                            String ch = readFrame(in);
                            if (ch.startsWith("FILE_CHUNK|")) {
                                String[] q = ch.split("\\|", 6);
                                String fid = q[3];
                                int seq = Integer.parseInt(q[4]);
                                byte[] data = Base64.getDecoder().decode(q[5]);
                                if (fid.equals(fileId)) {
                                    chunks[seq] = data;
                                    received++;
                                }
                            }
                        }
                        // expect FILE_END
                        String end = readFrame(in);
                        System.out.println("Received file " + filename + " from " + from + " (" + total + " chunks)");
                        // write file
                        File outFile = new File("received_" + filename);
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            for (int i = 0; i < total; i++) {
                                if (chunks[i] != null) fos.write(chunks[i]);
                            }
                        }
                        System.out.println("Saved to " + outFile.getAbsolutePath());
                    }
                }
            } else if (mode.equalsIgnoreCase("send")) {
                if (args.length < 6) {
                    System.out.println("send mode requires recipient and filepath");
                    return;
                }
                String recipient = args[4];
                String path = args[5];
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
                    byte[] chunk = new byte[len];
                    System.arraycopy(data, off, chunk, 0, len);
                    String b64 = Base64.getEncoder().encodeToString(chunk);
                    writeFrame(out, "FILE_CHUNK|" + recipient + "|" + fileId + "|" + i + "|" + b64);
                }
                writeFrame(out, "FILE_END|" + recipient + "|" + fileId);
                System.out.println("Sent file " + f.getName() + " to " + recipient + " (" + total + " chunks)");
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
