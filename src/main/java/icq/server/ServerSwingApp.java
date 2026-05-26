package icq.server;

import javax.swing.*;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.Map;

public class ServerSwingApp {
    private static final int MAX_TRANSCRIPT_CHARS = 200_000;
    private static final Color BG = new Color(8, 8, 8);
    private static final Color GOLD = new Color(240, 220, 220);
    private static final Color RED = new Color(220, 38, 38);
    private static final Color PANEL = new Color(18, 18, 18);
    private static final Color BORDER = new Color(92, 26, 26);

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ServerSwingApp::createUi);
    }

    private static void createUi() {
        JFrame frame = new JFrame("ICQ Server Control");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setSize(960, 560);
        frame.getContentPane().setBackground(BG);
        frame.setLayout(new BorderLayout(10, 10));

        JTextArea logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setBackground(PANEL);
        logArea.setCaretColor(RED);
        logArea.setForeground(GOLD);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 14));
        JScrollPane logScroll = new JScrollPane(logArea);

        DefaultListModel<String> sessionModel = new DefaultListModel<>();
        sessionModel.addElement(ServerLog.serverSession());
        sessionModel.addElement(ServerLog.publicSession());

        JList<String> sessionList = createSessionList(sessionModel);
        JScrollPane sessionScroll = new JScrollPane(sessionList);
        sessionScroll.setPreferredSize(new Dimension(220, 0));
        sessionScroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(BORDER), "Sessions", 0, 0, null, GOLD));

        Map<String, StringBuilder> transcripts = new LinkedHashMap<>();
        transcripts.put(ServerLog.serverSession(), new StringBuilder());
        transcripts.put(ServerLog.publicSession(), new StringBuilder());

        Runnable refreshLog = () -> {
            String key = sessionList.getSelectedValue();
            if (key == null) {
                logArea.setText("");
                return;
            }
            StringBuilder sb = transcripts.get(key);
            logArea.setText(sb == null ? "" : sb.toString());
            logArea.setCaretPosition(logArea.getDocument().getLength());
        };

        sessionList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                refreshLog.run();
            }
        });

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.setBackground(BG);
        JLabel label = new JLabel("Port:");
        label.setForeground(GOLD);
        JTextField portField = new JTextField("5555", 8);
        portField.setBackground(PANEL);
        portField.setForeground(GOLD);
        portField.setCaretColor(RED);
        portField.setBorder(BorderFactory.createLineBorder(BORDER));
        JButton startBtn = new JButton("Start");
        JButton stopBtn = new JButton("Stop");
        styleButton(startBtn, RED, true);
        styleButton(stopBtn, GOLD, false);
        stopBtn.setEnabled(false);
        top.add(label);
        top.add(portField);
        top.add(startBtn);
        top.add(stopBtn);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sessionScroll, logScroll);
        split.setResizeWeight(0.22);
        split.setDividerLocation(220);
        split.setBackground(BG);
        split.setBorder(null);

        frame.add(top, BorderLayout.NORTH);
        frame.add(split, BorderLayout.CENTER);

        final ChatServer[] serverHolder = new ChatServer[1];

        startBtn.addActionListener(e -> {
            try {
                int port = Integer.parseInt(portField.getText().trim());
                if (port < 1 || port > 65535) {
                    JOptionPane.showMessageDialog(frame, "Port must be between 1 and 65535.", "Invalid Port", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                ChatServer server = new ChatServer(port, (sessionKey, line) -> SwingUtilities.invokeLater(() -> {
                    StringBuilder sb = transcripts.computeIfAbsent(sessionKey, k -> {
                        if (!containsSession(sessionModel, k)) {
                            int insertAt = sessionModel.getSize();
                            for (int i = 0; i < sessionModel.getSize(); i++) {
                                String existing = sessionModel.getElementAt(i);
                                if (existing.equals(ServerLog.serverSession()) || existing.equals(ServerLog.publicSession())) {
                                    continue;
                                }
                                if (k.compareToIgnoreCase(existing) < 0) {
                                    insertAt = i;
                                    break;
                                }
                            }
                            sessionModel.insertElementAt(k, insertAt);
                        }
                        return new StringBuilder();
                    });
                    sb.append(line).append(System.lineSeparator());
                    trimTranscript(sb);
                    if (sessionKey.equals(sessionList.getSelectedValue())) {
                        refreshLog.run();
                    }
                }));
                if (!server.start()) {
                    JOptionPane.showMessageDialog(frame, "Server failed to start. Check the selected port.", "Start Failed", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                serverHolder[0] = server;
                startBtn.setEnabled(false);
                stopBtn.setEnabled(true);
                portField.setEnabled(false);
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(frame, "Port must be a number.", "Invalid Port", JOptionPane.ERROR_MESSAGE);
            }
        });

        stopBtn.addActionListener(e -> {
            if (serverHolder[0] != null) {
                serverHolder[0].stop();
                serverHolder[0] = null;
            }
            startBtn.setEnabled(true);
            stopBtn.setEnabled(false);
            portField.setEnabled(true);
        });

        refreshLog.run();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private static JList<String> createSessionList(DefaultListModel<String> sessionModel) {
        JList<String> sessionList = new JList<>(sessionModel);
        sessionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sessionList.setSelectedIndex(0);
        sessionList.setBackground(new Color(14, 14, 14));
        sessionList.setSelectionBackground(new Color(127, 29, 29));
        sessionList.setSelectionForeground(Color.WHITE);
        sessionList.setForeground(GOLD);
        sessionList.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        sessionList.setFixedCellHeight(28);
        return sessionList;
    }

    private static boolean containsSession(DefaultListModel<String> model, String key) {
        for (int i = 0; i < model.getSize(); i++) {
            if (model.getElementAt(i).equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static void trimTranscript(StringBuilder transcript) {
        if (transcript.length() <= MAX_TRANSCRIPT_CHARS) {
            return;
        }
        int trimTo = transcript.length() - MAX_TRANSCRIPT_CHARS;
        int nextLine = transcript.indexOf(System.lineSeparator(), trimTo);
        transcript.delete(0, nextLine >= 0 ? nextLine + System.lineSeparator().length() : trimTo);
    }

    private static void styleButton(JButton button, Color fg, boolean filled) {
        button.setForeground(filled ? Color.WHITE : fg);
        button.setBackground(filled ? fg : PANEL);
        button.setBorder(BorderFactory.createLineBorder(fg));
        button.setFocusPainted(false);
    }
}
