import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class ChatClientGui {
    private JFrame frame;
    private JTextArea area;
    private JTextField input;
    private JButton sendBtn;
    private JButton fileBtn;

    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private String username;

    public ChatClientGui(String host, int port, String username) throws IOException {
        this.username = username;
        socket = new Socket(host, port);
        in = new DataInputStream(socket.getInputStream());
        out = new DataOutputStream(socket.getOutputStream());
        writeFrame(out, "LOGIN|" + username);
        buildGui();
        startReader();
    }

    private void buildGui() {
        frame = new JFrame("Chat - " + username);
        area = new JTextArea(20, 50);
        area.setEditable(false);
        input = new JTextField(40);
        sendBtn = new JButton("Send");
        fileBtn = new JButton("Send File");

        JPanel p = new JPanel();
        p.add(input);
        p.add(sendBtn);
        p.add(fileBtn);

        frame.getContentPane().add(new JScrollPane(area), BorderLayout.CENTER);
        frame.getContentPane().add(p, BorderLayout.SOUTH);
        frame.pack();
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setVisible(true);

        sendBtn.addActionListener(e -> sendText());
        input.addActionListener(e -> sendText());
        fileBtn.addActionListener(e -> chooseAndSendFile());
    }

    private void startReader() {
        Thread t = new Thread(() -> {
            try {
                String line;
                while (true) {
                    try { line = readFrame(in); } catch (EOFException eof) { break; }
                    if (line == null) break;
                    String l = line;
                    SwingUtilities.invokeLater(() -> handleServerLine(l));
                }
            } catch (IOException ignored) {}
        });
        t.setDaemon(true);
        t.start();
    }

    private void handleServerLine(String line) {
        if (line.startsWith("MSG|")) {
            String[] p = line.split("\\|", 4);
            if (p.length >= 4) area.append("[" + p[1] + "] " + p[3] + "\n");
        } else if (line.startsWith("FILE|")) {
            String[] p = line.split("\\|", 5);
            if (p.length >= 5) {
                String from = p[1];
                String filename = p[3];
                String b64 = p[4];
                try {
                    byte[] data = Base64.getDecoder().decode(b64);
                    File outFile = new File("received_" + filename);
                    Files.write(outFile.toPath(), data);
                    area.append("[FILE] from " + from + " saved to " + outFile.getAbsolutePath() + "\n");
                } catch (IOException e) {
                    area.append("Failed to save file: " + e.getMessage() + "\n");
                }
            }
        } else {
            area.append(line + "\n");
        }
    }

    private void sendText() {
        String text = input.getText().trim();
        if (text.isEmpty()) return;
        try { writeFrame(out, "MSG|ALL|" + text); } catch (IOException ignored) {}
        input.setText("");
    }

    private void chooseAndSendFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            File f = chooser.getSelectedFile();
            try {
                byte[] data = Files.readAllBytes(f.toPath());
                String b64 = Base64.getEncoder().encodeToString(data);
                try { writeFrame(out, "FILE|ALL|" + f.getName() + "|" + b64); } catch (IOException ignored) {}
                area.append("Sent file: " + f.getName() + "\n");
            } catch (IOException e) {
                area.append("Failed to send file: " + e.getMessage() + "\n");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String host = args.length >= 1 ? args[0] : "localhost";
        int port = args.length >= 2 ? Integer.parseInt(args[1]) : 12345;
        String username;
        if (args.length >= 3) username = args[2];
        else username = JOptionPane.showInputDialog("Username:");
        if (username == null || username.trim().isEmpty()) return;
        new ChatClientGui(host, port, username.trim());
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
