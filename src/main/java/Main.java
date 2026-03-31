import java.io.*;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.database.*;
import javax.sound.sampled.*;
import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.net.HttpURLConnection;
import java.net.URL;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.*;
import java.io.Serializable;
import java.util.*;

class Memo implements Serializable {
  private static final long serialVersionUID = 1L;
  String text;
  Color bgColor;
  Color numColor;
  Color textColor;
  String repeat;
  String startTime;
  String endTime;
  boolean alarm;
  String wavPath;

  // 修正：個別の日の状態を記録
  Set<String> doneDates = new HashSet<>(); // チェックした日付 (yyyy-MM-dd)
  Set<String> hiddenDates = new HashSet<>(); // 個別に削除した日付 (yyyy-MM-dd)

  Memo(String text, Color bg, Color num, Color txt, String repeat, String start, String end,
      boolean alarm, String wav) {
    this.text = text;
    this.bgColor = bg;
    this.numColor = num;
    this.textColor = txt;
    this.repeat = repeat;
    this.startTime = start;
    this.endTime = end;
    this.alarm = alarm;
    this.wavPath = wav;
  }
}


// Mainクラスの中
public class Main {

  // Roomクラスは Main の中で定義する
  static class Room implements Serializable {
    private static final long serialVersionUID = 1L;
    String roomName, keyword, password;
    Map<String, List<Memo>> memoMap = new HashMap<>();
    Map<String, String> monthImages = new HashMap<>();
    Map<String, Integer> monthOpacities = new HashMap<>();

    public Room(String name, String key, String pass) {
      this.roomName = name;
      this.keyword = key;
      this.password = pass;
    }

    @Override
    public String toString() {
      return roomName;
    }
  }

  // --- ここから下は Main クラスの直属の変数 ---
  static Memo draggingMemo = null;
  static String dragSourceDate = null;
  static JFrame frame;
  static JPanel calendarPanel;
  static JPanel rightPanel;
  static JLabel monthLabel;
  static LocalDate displayDate;

  // --- データ保持用の変数 ---
  static Map<String, List<Memo>> memoMap = new HashMap<>();
  static Map<String, String> monthImages = new HashMap<>();
  static Map<String, Integer> monthOpacities = new HashMap<>();
  static Map<String, String> weatherCache = new HashMap<>();
  static int selectedCityIndex = 12;

  // --- ルーム管理用の変数 ---
  static Room currentRoom = null;
  static List<Room> savedRooms = new ArrayList<>();
  static final String SAVE_FILE = "calendar_data.dat";

  // (PREFECTURES や playSound メソッドはそのまま...)

  static final String[][] PREFECTURES = {{"北海道", "016000"}, {"青森", "020000"}, {"岩手", "030000"},
      {"宮城", "040000"}, {"秋田", "050000"}, {"山形", "060000"}, {"福島", "070000"}, {"茨城", "080000"},
      {"栃木", "090000"}, {"群馬", "100000"}, {"埼玉", "110000"}, {"千葉", "120000"}, {"東京", "130000"},
      {"神奈川", "140000"}, {"新潟", "150000"}, {"富山", "160000"}, {"石川", "170000"}, {"福井", "180000"},
      {"山梨", "190000"}, {"長野", "200000"}, {"岐阜", "210000"}, {"静岡", "220000"}, {"愛知", "230000"},
      {"三重", "240000"}, {"滋賀", "250000"}, {"京都", "260000"}, {"大阪", "270000"}, {"兵庫", "280000"},
      {"奈良", "290000"}, {"和歌山", "300000"}, {"鳥取", "310000"}, {"島根", "320000"}, {"岡山", "330000"},
      {"広島", "340000"}, {"山口", "350000"}, {"徳島", "360000"}, {"香川", "370000"}, {"愛媛", "380000"},
      {"高知", "390000"}, {"福岡", "400000"}, {"佐賀", "410000"}, {"長崎", "420000"}, {"熊本", "430000"},
      {"大分", "440000"}, {"宮崎", "450000"}, {"鹿児島", "460100"}, {"沖縄", "471000"}};

  // --- 音を鳴らすメソッド ---
  static void playSound(String path) {
    if (path == null || path.isEmpty())
      return;
    new Thread(() -> {
      try {
        File file = new File(path);
        AudioInputStream ais = AudioSystem.getAudioInputStream(file);
        Clip clip = AudioSystem.getClip();
        clip.open(ais);
        clip.start();
      } catch (Exception e) {
        System.out.println("再生エラー: " + e.getMessage());
      }
    }).start();
  }

  public static void main(String[] args) {
    // 1. Firebaseの初期化
    try {
        // home/user/my-app/ に置いた JSONファイル
        FileInputStream serviceAccount = new FileInputStream("serviceAccountKey.json");

        FirebaseOptions options = FirebaseOptions.builder()
            .setCredentials(GoogleCredentials.fromStream(serviceAccount))
            // ↓ あなたのFirebase画面に表示されているURLに書き換えてください
            .setDatabaseUrl("https://my-app-f1911-default-rtdb.firebaseio.com/") 
            .build();

        FirebaseApp.initializeApp(options);
        System.out.println("Firebase接続成功！");
    } catch (Exception e) {
        System.out.println("Firebase接続エラー: " + e.getMessage());
        // 鍵がない場合などはここで止まる可能性があります
    }

    // フォント設定 (略) ...
    Font japaneseFont = new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    UIManager.put("Button.font", japaneseFont);
    // ... 他のUIManager設定 ...

    loadData(); // 保存ファイルを読み込む

    if (currentRoom == null) {
        showRegisterDialog();
    } else {
        // ★ 追加：すでにルームがあるなら、サーバーの更新を監視し始める
        startListening(currentRoom.keyword);
    }

    // アラーム監視タイマー
    new javax.swing.Timer(60000, e -> {
      // nullチェックを入れておくとより安全です
      if (currentRoom == null)
        return;

      String nowTime = java.time.LocalTime.now().toString().substring(0, 5);
      List<Memo> todayMemos = getMemosForDate(LocalDate.now());
      for (Memo m : todayMemos) {
        if (m.alarm && m.startTime.equals(nowTime)) {
          playSound(m.wavPath);
          JOptionPane.showMessageDialog(frame, "【通知】" + m.text, "アラーム",
              JOptionPane.INFORMATION_MESSAGE);
        }
      }
    }).start();

    SwingUtilities.invokeLater(() -> {
      createAndShowGUI();
    });
  }// ★ main メソッドはここで閉じる

//--- サーバーへデータを飛ばす (自分がメモを書いた時に呼ぶ) ---
 static void syncToServer() {
        if (currentRoom == null) return;
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("rooms/" + currentRoom.keyword);
        ref.setValueAsync(currentRoom); 
    }

    static void startListening(String keyword) {
   if (keyword == null) return;
   DatabaseReference ref = FirebaseDatabase.getInstance().getReference("rooms/" + keyword);
   
   ref.addValueEventListener(new ValueEventListener() {
     @Override
     public void onDataChange(DataSnapshot snapshot) {
       if (snapshot.exists()) {
         Room serverRoom = snapshot.getValue(Room.class);
         // パスワードが一致しているかチェック
         if (serverRoom != null && serverRoom.password.equals(currentRoom.password)) {
           // ローカルのデータを更新して再描画
           currentRoom = serverRoom;
           memoMap = currentRoom.memoMap;
           monthImages = currentRoom.monthImages;
           monthOpacities = currentRoom.monthOpacities;
           
           refreshCalendar(); // 画面をパッと書き換える
         }
       }
     }
     @Override public void onCancelled(DatabaseError error) {}
   });
 }
  
  static void showRegisterDialog() {
        JTextField nameField = new JTextField();
        JTextField keyField = new JTextField();
        JPasswordField passField = new JPasswordField();

        Object[] message = {
            "カレンダーを始める前にルームを作成してください。",
            "ルーム名 (表示名):", nameField,
            "合言葉 (ID):", keyField,
            "パスワード:", passField
        };

        int option = JOptionPane.showConfirmDialog(null, message, "新規ルーム登録", JOptionPane.OK_CANCEL_OPTION);

        if (option == JOptionPane.OK_OPTION) {
            String name = nameField.getText().trim();
            String key = keyField.getText().trim(); 
            String pass = new String(passField.getPassword()).trim();

            if (name.isEmpty() || key.isEmpty() || pass.isEmpty()) {
                JOptionPane.showMessageDialog(null, "すべての項目を入力してください。");
                showRegisterDialog();
                return;
            }

            // ルームを作成して設定
            currentRoom = new Room(name, key, pass);
            savedRooms.add(currentRoom);
            memoMap = currentRoom.memoMap;
            monthImages = currentRoom.monthImages;
            monthOpacities = currentRoom.monthOpacities;

            saveData();       // PCに保存
            syncToServer();   // ★Firebaseに保存
            startListening(currentRoom.keyword); // ★監視開始

            if (frame != null) frame.dispose();
            createAndShowGUI();
        } else {
            if (currentRoom == null) System.exit(0);
        }
    }
  static void showCreateRoomDialog() {
    JTextField roomNameField = new JTextField();
    JTextField keyField = new JTextField();
    JPasswordField passField = new JPasswordField();

    Object[] message = {
      "新しいルーム名を入力してください:", roomNameField,
      "合言葉 (ID):", keyField,
      "パスワード:", passField
    };

    int option = JOptionPane.showConfirmDialog(null, message, "➕ ルーム作成", JOptionPane.OK_CANCEL_OPTION);

    if (option == JOptionPane.OK_OPTION) {
      String name = roomNameField.getText().trim();
      String key = keyField.getText().trim();
      String pass = new String(passField.getPassword()).trim();

      if (name.isEmpty() || key.isEmpty() || pass.isEmpty()) {
        JOptionPane.showMessageDialog(null, "すべての項目を入力してください。");
        showCreateRoomDialog(); // やり直し
        return;
      }

      // 新しいルームを作成
      Room newRoom = new Room(name, key, pass);
      savedRooms.add(newRoom);
      saveData();

      JOptionPane.showMessageDialog(null, "ルーム「" + name + "」を作成しました！");
      showRoomMenu(); // メニューに戻る
    } else {
      showRoomMenu(); // キャンセルしてもメニューに戻る
    }
  }

  static void refreshCalendar() {
    if (calendarPanel != null) {
      calendarPanel.removeAll(); // 一旦中身を空にする
      // ここにカレンダーを描画する既存のロジック（日付ボタンを作る処理など）を呼び出すか、
      // createAndShowGUI() 内で行っている描画処理をここにまとめます。

      updateCalendar();

      calendarPanel.revalidate();
      calendarPanel.repaint();
    }
  }

  // ルーム削除ボタンなどの処理
  static void deleteCurrentRoom() {
    if (currentRoom == null) return;

    int confirm = JOptionPane.showConfirmDialog(frame, 
        "現在のルーム「" + currentRoom.roomName + "」を完全に削除しますか？", 
        "削除確認", JOptionPane.YES_NO_OPTION);

    if (confirm == JOptionPane.YES_OPTION) {
      savedRooms.remove(currentRoom); // リストから削除
      currentRoom = null;
      saveData();

      // ★ ここがポイント！
      if (savedRooms.isEmpty()) {
        // 1つもルームが残っていないなら、最初の登録画面へ
        JOptionPane.showMessageDialog(null, "すべてのルームが削除されました。新しく作成してください。");
        if (frame != null) frame.dispose();
        showRegisterDialog();
      } else {
        // まだ他のルームがあるなら、ルーム選択メニューへ戻る
        JOptionPane.showMessageDialog(null, "ルームを削除しました。別のルームを選択してください。");
        showRoomMenu(); 
      }
    }
  }
  // --- GUI作成メソッド（独立させる） ---
  static void createAndShowGUI() {
    displayDate = LocalDate.now().withDayOfMonth(1);

    frame = new JFrame("カレンダー");
    frame.setSize(1300, 850);
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    frame.setLayout(new BorderLayout());

    // 上部パネル
    JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));

    JButton userBtn = new JButton("👤");
    userBtn.addActionListener(e -> showRoomMenu());
    topPanel.add(userBtn);

    JButton bgBtn = new JButton("🖼️ 画像");
    bgBtn.addActionListener(e -> showImageConfig());
    topPanel.add(bgBtn);

    JButton pY = new JButton("<< 前年");
    JButton pM = new JButton("< 前月");
    JButton todayBtn = new JButton("今日");
    monthLabel = new JLabel("", SwingConstants.CENTER);
    monthLabel.setFont(new Font("SansSerif", Font.BOLD, 22));
    monthLabel.setPreferredSize(new Dimension(180, 30));
    JButton nM = new JButton("次月 >");
    JButton nY = new JButton("次年 >>");

    JComboBox<String> cityBox = new JComboBox<>();
    for (String[] p : PREFECTURES)
      cityBox.addItem(p[0]);
    cityBox.setSelectedIndex(selectedCityIndex);
    cityBox.addActionListener(e -> {
      selectedCityIndex = cityBox.getSelectedIndex();
      saveData();
      fetchWeatherData(PREFECTURES[selectedCityIndex][1]);
    });

    topPanel.add(pY);
    topPanel.add(pM);
    topPanel.add(todayBtn);
    topPanel.add(monthLabel);
    topPanel.add(nM);
    topPanel.add(nY);
    topPanel.add(new JLabel(" 地域:"));
    topPanel.add(cityBox);

    JButton searchBtn = new JButton("検索");
    searchBtn.addActionListener(e -> showSearchDialog());
    topPanel.add(searchBtn);

    JButton exportBtn = new JButton("CSV保存");
    exportBtn.addActionListener(e -> exportToCSV());
    topPanel.add(exportBtn);

    frame.add(topPanel, BorderLayout.NORTH);

    // --- 中央：カレンダーパネル（背景画像対応版） ---
    // --- 中央：カレンダーパネル（ここから上書き） ---
    calendarPanel = new JPanel() {
      @Override
      protected void paintComponent(Graphics g) {
        Graphics2D g2d = (Graphics2D) g;

        // ★ここが「年-月」で画像を探す処理
        String key =
            displayDate.getYear() + "-" + String.format("%02d", displayDate.getMonthValue());
        String imagePath = monthImages.get(key);

        if (imagePath != null && new File(imagePath).exists()) {
          Image img = new ImageIcon(imagePath).getImage();

          // 年月ごとの透明度を取得（設定がなければ60%）
          float opacity = monthOpacities.getOrDefault(key, 60) / 100f;
          g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity));

          // 画像を描画
          g2d.drawImage(img, 0, 0, getWidth(), getHeight(), this);

          // 透明度を戻す
          g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));

          // 文字を見やすくするための薄い白幕
          g2d.setColor(new Color(255, 255, 255, 40));
          g2d.fillRect(0, 0, getWidth(), getHeight());
        }

        // 画像を描いた後に、日付や天気の文字を重ねる
        super.paintComponent(g);
      }
    };

    // PCで画像を見せるための呪文
    calendarPanel.setOpaque(false);

    // 3. スクロール枠に入れ、その枠もすべて透明にする
    JScrollPane scrollPane = new JScrollPane(calendarPanel);
    scrollPane.setOpaque(false);
    scrollPane.getViewport().setOpaque(false);
    scrollPane.setBorder(BorderFactory.createEmptyBorder()); // 枠線も消すとスッキリします

    // 4. 画面に追加
    frame.add(scrollPane, BorderLayout.CENTER);

    // リスナー登録（1回だけ！）
    setupSlideAndDragListener();
    // --- ここまで ---

    // 右側：詳細パネル
    rightPanel = new JPanel(new BorderLayout());
    rightPanel.setPreferredSize(new Dimension(350, 0));
    rightPanel.setBackground(Color.WHITE);
    rightPanel.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Color.LIGHT_GRAY));
    frame.add(rightPanel, BorderLayout.EAST);

    // イベント登録
    pY.addActionListener(e -> {
      displayDate = displayDate.minusYears(1);
      updateCalendar();
    });
    pM.addActionListener(e -> {
      displayDate = displayDate.minusMonths(1);
      updateCalendar();
    });
    nM.addActionListener(e -> {
      displayDate = displayDate.plusMonths(1);
      updateCalendar();
    });
    nY.addActionListener(e -> {
      displayDate = displayDate.plusYears(1);
      updateCalendar();
    });
    todayBtn.addActionListener(e -> {
      displayDate = LocalDate.now().withDayOfMonth(1);
      updateCalendar();
    });

    fetchWeatherData(PREFECTURES[selectedCityIndex][1]);
    updateCalendar();
    showDetailWindow(LocalDate.now());
    frame.setVisible(true);
  }

  // --- 👤 ルームボタンを押した時の処理 ---
  static void showRoomMenu() {
    JPanel panel = new JPanel(new BorderLayout(10, 10));
    panel.setPreferredSize(new Dimension(400, 350)); // 少し高さを広げると見やすいです

    // 1. ルーム作成ボタン
    JButton createBtn = new JButton("➕ 新しいルームを作る");
    createBtn.addActionListener(e -> {
      Window win = SwingUtilities.getWindowAncestor(panel);
      if (win != null) win.dispose();
      showCreateRoomDialog(); // ルーム作成ダイアログへ
    });
    panel.add(createBtn, BorderLayout.NORTH);

    // 2. ルーム一覧
    DefaultListModel<Room> listModel = new DefaultListModel<>();
    for (Room r : savedRooms) {
      listModel.addElement(r);
    }
    JList<Room> roomList = new JList<>(listModel);
    // ルーム名を表示するための設定
    roomList.setCellRenderer((list, value, index, isSelected, cellHasFocus) -> {
      JLabel label = new JLabel(value.roomName);
      label.setOpaque(true);
      if (isSelected) {
        label.setBackground(list.getSelectionBackground());
        label.setForeground(list.getSelectionForeground());
      }
      return label;
    });

    if (currentRoom != null) {
      roomList.setSelectedValue(currentRoom, true);
    }

    JScrollPane scroll = new JScrollPane(roomList);
    scroll.setBorder(BorderFactory.createTitledBorder("参加中のルーム一覧"));
    panel.add(scroll, BorderLayout.CENTER);

    // 3. 下部ボタンパネル
    JPanel actionPanel = new JPanel(new GridLayout(1, 2, 5, 5));
    JButton selectBtn = new JButton("ルームに入る");
    JButton deleteBtn = new JButton("削除");
    actionPanel.add(selectBtn);
    actionPanel.add(deleteBtn);
    panel.add(actionPanel, BorderLayout.SOUTH);

    // 【入る処理】
    selectBtn.addActionListener(e -> {
      Room selected = roomList.getSelectedValue();
      if (selected == null) {
        JOptionPane.showMessageDialog(panel, "ルームを選択してください。");
        return;
      }
      currentRoom = selected;
      memoMap = currentRoom.memoMap;
      monthImages = currentRoom.monthImages;
      monthOpacities = currentRoom.monthOpacities;
      saveData();
      
      Window win = SwingUtilities.getWindowAncestor(panel);
      if (win != null) win.dispose();
      
      if (frame != null) frame.dispose();
      createAndShowGUI(); // カレンダーを再起動して反映
    });

    // 【削除処理】
    deleteBtn.addActionListener(e -> {
      Room selected = roomList.getSelectedValue();
      if (selected == null) return;

      int confirm = JOptionPane.showConfirmDialog(panel, "「" + selected.roomName + "」を削除しますか？\n中のメモもすべて消去されます。", "削除の確認", JOptionPane.YES_NO_OPTION);
      if (confirm != JOptionPane.YES_OPTION) return;

      savedRooms.remove(selected);
      saveData();

      Window win = SwingUtilities.getWindowAncestor(panel);
      if (win != null) win.dispose();

      if (currentRoom == selected) {
        currentRoom = null;
        memoMap = new HashMap<>();
        if (frame != null) frame.dispose();
        showRegisterDialog(); // 現在のルームを消したなら登録画面へ
      } else {
        showRoomMenu(); // 別のを消しただけならメニューを出し直す
      }
    });

    JOptionPane.showOptionDialog(frame, panel, "👤 ルーム管理", JOptionPane.DEFAULT_OPTION,
        JOptionPane.PLAIN_MESSAGE, null, new Object[] {}, null);
  }
  static void syncRoomData() {
    if (currentRoom == null)
      return;

    // FirebaseのURL（後で自分のURLに書き換えます）
    String baseUrl = "https://あなたのプロジェクトID.firebaseio.com/rooms/" + currentRoom.keyword + ".json";

    new Thread(() -> {
      try {
        // --- データの取得（ダウンロード） ---
        URL url = new URL(baseUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");

        if (conn.getResponseCode() == 200) {
          // ここで取得したデータを解析して memoMap や monthImages を更新します
          // ※解析にはJSONライブラリがないと少し複雑なので、まずは「送信」から作ります
          System.out.println(currentRoom.roomName + " のデータを同期中...");
        }
      } catch (Exception e) {
        e.printStackTrace();
      }
    }).start();
  }

  static void uploadToRoom() {
    if (currentRoom == null)
      return;

    new Thread(() -> {
      try {
        String baseUrl =
            "https://あなたのプロジェクトID.firebaseio.com/rooms/" + currentRoom.keyword + ".json";
        URL url = new URL(baseUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("PUT"); // 上書き保存
        conn.setDoOutput(true);

        // ここで memoMap, monthImages, 通知音設定などを一つの文字列にして送信します
        String data = "{ \"memo\": \"...\", \"image\": \"...\" }";

        OutputStream os = conn.getOutputStream();
        os.write(data.getBytes("UTF-8"));
        os.close();

        System.out.println("ルーム「" + currentRoom.roomName + "」に同期完了！");
      } catch (Exception e) {
        System.out.println("同期失敗: " + e.getMessage());
      }
    }).start();
  }


  // --- 🖼️ 背景画像ボタンを押した時の処理 ---
  static void showImageConfig() {
    JPanel mainPanel = new JPanel(new BorderLayout(15, 15));

    // --- 1. 年の選択 ---
    JPanel yearPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
    yearPanel.add(new JLabel("設定する年:"));
    int currentYear = LocalDate.now().getYear();
    Integer[] years = new Integer[101];
    for (int i = 0; i <= 100; i++)
      years[i] = currentYear - 50 + i;
    JComboBox<Integer> yearCombo = new JComboBox<>(years);
    yearCombo.setSelectedItem(displayDate.getYear());
    yearPanel.add(yearCombo);

    JButton selectAllBtn = new JButton("全選択");
    JButton deselectAllBtn = new JButton("解除");
    yearPanel.add(selectAllBtn);
    yearPanel.add(deselectAllBtn);

    // --- 2. 月の選択 ---
    JPanel monthCheckPanel = new JPanel(new GridLayout(6, 2, 5, 5));
    monthCheckPanel.setBorder(BorderFactory.createTitledBorder("編集する月"));
    JCheckBox[] monthBoxes = new JCheckBox[13];
    for (int m = 1; m <= 12; m++) {
      monthBoxes[m] = new JCheckBox(m + "月");
      if (m == displayDate.getMonthValue())
        monthBoxes[m].setSelected(true);
      monthCheckPanel.add(monthBoxes[m]);
    }

    selectAllBtn.addActionListener(e -> {
      for (int m = 1; m <= 12; m++)
        monthBoxes[m].setSelected(true);
    });
    deselectAllBtn.addActionListener(e -> {
      for (int m = 1; m <= 12; m++)
        monthBoxes[m].setSelected(false);
    });

    // --- 3. 右側：操作メニュー ---
    JPanel actionPanel = new JPanel();
    actionPanel.setLayout(new BoxLayout(actionPanel, BoxLayout.Y_AXIS));
    JTextField pathDisplay = new JTextField("画像未選択", 15);
    pathDisplay.setEditable(false);

    JButton selBtn = new JButton("📸 画像を選択");
    selBtn.addActionListener(e -> {
      JFileChooser fc = new JFileChooser();
      if (fc.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
        pathDisplay.setText(fc.getSelectedFile().getAbsolutePath());
      }
    });

    JButton delBtn = new JButton("🗑️ 選択した月の画像を削除");
    delBtn.setForeground(Color.RED);

    JSlider opacitySlider = new JSlider(0, 100, 60);
    opacitySlider.setMajorTickSpacing(50);
    opacitySlider.setPaintLabels(true);

    actionPanel.add(new JLabel("1. 画像を選ぶ"));
    actionPanel.add(pathDisplay);
    actionPanel.add(selBtn);
    actionPanel.add(Box.createVerticalStrut(10));
    actionPanel.add(new JLabel("2. 透明度"));
    actionPanel.add(opacitySlider);
    actionPanel.add(Box.createVerticalStrut(20));
    actionPanel.add(delBtn);

    mainPanel.add(yearPanel, BorderLayout.NORTH);
    mainPanel.add(monthCheckPanel, BorderLayout.WEST);
    mainPanel.add(actionPanel, BorderLayout.CENTER);

    // --- 4. 削除ボタンの処理 (メソッド内に含める) ---
    delBtn.addActionListener(e -> {
      int confirm = JOptionPane.showConfirmDialog(frame, "選択した月の画像をすべて削除しますか？", "確認",
          JOptionPane.YES_NO_OPTION);
      if (confirm == JOptionPane.YES_OPTION) {
        int selectedYear = (int) yearCombo.getSelectedItem();
        for (int m = 1; m <= 12; m++) {
          if (monthBoxes[m].isSelected()) {
            String key = selectedYear + "-" + String.format("%02d", m);
            monthImages.remove(key);
            monthOpacities.remove(key);
            if (currentRoom != null) {
              currentRoom.monthImages.remove(key);
              currentRoom.monthOpacities.remove(key);
            }
          }
        }
        updateCalendar();
        saveData();
        pathDisplay.setText("画像未選択");
      }
    });

    // --- 5. OKを押した時の処理 ---
    if (JOptionPane.showConfirmDialog(frame, mainPanel, "年単位・一括画像編集", JOptionPane.OK_CANCEL_OPTION,
        JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {

      int selectedYear = (int) yearCombo.getSelectedItem();
      String newPath = pathDisplay.getText();

      if (!newPath.equals("画像未選択")) {
        for (int m = 1; m <= 12; m++) {
          if (monthBoxes[m].isSelected()) {
            String key = selectedYear + "-" + String.format("%02d", m);
            monthImages.put(key, newPath);
            monthOpacities.put(key, opacitySlider.getValue());
            if (currentRoom != null) {
              currentRoom.monthImages.put(key, newPath);
              currentRoom.monthOpacities.put(key, opacitySlider.getValue());
            }
          }
        }
        updateCalendar();
        saveData();
      }
    }
  } // ★ ここで showImageConfig が終了！

  static void updateCalendar() {
    calendarPanel.removeAll();
    calendarPanel.setLayout(new GridLayout(0, 7, 2, 2));
    monthLabel.setText(displayDate.getYear() + "年 " + displayDate.getMonthValue() + "月");

    String[] weeks = {"日", "月", "火", "水", "木", "金", "土"};
    for (String w : weeks) {
      JLabel l = new JLabel(w, SwingConstants.CENTER);
      l.setOpaque(false); // ★透明にする
      if (w.equals("日"))
        l.setForeground(Color.RED);
      else if (w.equals("土"))
        l.setForeground(Color.BLUE);
      calendarPanel.add(l);
    }

    LocalDate firstDay = displayDate.withDayOfMonth(1);
    int offset = firstDay.getDayOfWeek().getValue() % 7;
    LocalDate start = firstDay.minusDays(offset);

    for (int i = 0; i < 42; i++) {
      addDayButton(start.plusDays(i),
          start.plusDays(i).getMonthValue() == displayDate.getMonthValue());
    }

    calendarPanel.revalidate();
    calendarPanel.repaint();
  }

  static void addDayButton(LocalDate date, boolean isCurrentMonth) {
    JButton btn = new JButton();

    // --- 画像メインのための透明設定 ---
    btn.setContentAreaFilled(false); // ボタンの背景を透明にする
    btn.setFocusPainted(false); // クリック時の枠線を消す
    btn.setVerticalAlignment(SwingConstants.TOP);

    // 今日の日付ならオレンジの枠、それ以外は薄い半透明の枠
    if (date.equals(LocalDate.now())) {
      btn.setBorder(BorderFactory.createLineBorder(Color.ORANGE, 2));
    } else {
      btn.setBorder(BorderFactory.createLineBorder(new Color(200, 200, 200, 50)));
    }

    List<Memo> memos = getMemosForDate(date);
    String holiday = getHolidayName(date);

    // --- HTMLで文字を描画（祝日・天気・メモの●） ---
    StringBuilder html = new StringBuilder("<html><center>");
    String color = isCurrentMonth ? "black" : "silver";

    if (date.getDayOfWeek().getValue() == 7 || holiday != null)
      color = "red";
    else if (date.getDayOfWeek().getValue() == 6)
      color = "blue";

    String dateText = isCurrentMonth ? String.valueOf(date.getDayOfMonth())
        : date.getMonthValue() + "/" + date.getDayOfMonth();

    html.append("<b style='color:").append(color).append(";'>").append(dateText).append("</b>");

    if (holiday != null) {
      html.append("<br><font size='2' color='red'>").append(holiday).append("</font>");
    }

    String info = weatherCache.getOrDefault(date.toString(), "");
    if (!info.isEmpty()) {
      String icon = getWeatherIcon(info);
      html.append("<br><font size='5'>").append(icon).append("</font>");
      String extra =
          info.replace("晴れ", "").replace("くもり", "").replace("雨", "").replace("雪", "").trim();
      if (!extra.isEmpty()) {
        html.append("<br><font size='2' color='gray'>").append(extra).append("</font>");
      }
    }

    for (Memo m : memos) {
      if (m.hiddenDates != null && m.hiddenDates.contains(date.toString()))
        continue;
      String hex = String.format("#%02x%02x%02x", m.textColor.getRed(), m.textColor.getGreen(),
          m.textColor.getBlue());
      html.append("<br><font color='").append(hex).append("'>●</font>");
    }
    btn.setText(html.append("</center></html>").toString());
    btn.setName(date.toString());

    // --- イベント設定 ---

    // 1. クリックで詳細を開く
    btn.addActionListener(e -> showDetailWindow(date));

    // 2. ドラッグ操作の設定
    btn.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
      @Override
      public void mouseDragged(java.awt.event.MouseEvent e) {
        if (draggingMemo == null) {
          List<Memo> memosForDrag = getMemosForDate(date);
          if (!memosForDrag.isEmpty()) {
            draggingMemo = memosForDrag.get(0);
            dragSourceDate = date.toString();
            frame.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.MOVE_CURSOR));
            System.out.println("ドラッグ開始: " + draggingMemo.text);
          }
        }
      }
    });

    calendarPanel.add(btn);
  }

  // JSON配列を抽出する補助メソッド (fetchWeatherDataのすぐ下に追加)
  static String[] extractArray(String json, String key) {
    try {
      String target = "\"" + key + "\":[";
      int start = json.indexOf(target) + target.length();
      int end = json.indexOf("]", start);
      return json.substring(start, end).split(",");
    } catch (Exception e) {
      return new String[0];
    }
  }

  static void showDetailWindow(LocalDate date) {
    rightPanel.removeAll();

    // --- ここが重要：content の定義を最初に行う ---
    JPanel content = new JPanel();
    content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
    content.setBackground(Color.WHITE);
    content.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));

    // 日付の表示
    JLabel dateTitle = new JLabel(date.toString());
    dateTitle.setFont(new Font("SansSerif", Font.BOLD, 24));
    content.add(dateTitle);

    // --- 天気情報の表示 (気温・降水確率含む) ---
    String info = weatherCache.getOrDefault(date.toString(), "予報なし");
    JLabel weatherLabel = new JLabel("予報: " + info);
    weatherLabel.setFont(new Font("SansSerif", Font.PLAIN, 16));
    weatherLabel.setForeground(new Color(50, 50, 50));
    content.add(weatherLabel);

    content.add(Box.createVerticalStrut(20));

    // 予定一覧の表示
    String dateKey = date.toString();
    for (Memo m : getMemosForDate(date)) {
      JPanel mP = new JPanel(new BorderLayout());
      mP.setBackground(new Color(245, 245, 245));
      mP.setMaximumSize(new Dimension(320, 60));

      // チェックボックス (その日だけ)
      boolean isDoneThisDay = m.doneDates != null && m.doneDates.contains(dateKey);
      JCheckBox doneCB = new JCheckBox("", isDoneThisDay);
      doneCB.addActionListener(e -> {
        if (m.doneDates == null)
          m.doneDates = new HashSet<>();
        if (doneCB.isSelected())
          m.doneDates.add(dateKey);
        else
          m.doneDates.remove(dateKey);
        saveData();
        updateCalendar();
        showDetailWindow(date);
      });

      // 時間と内容の表示
      String timeRange = m.startTime + (m.endTime.isEmpty() ? "" : " 〜 " + m.endTime);
      String textHtml = isDoneThisDay ? "<s>" + m.text + "</s>" : m.text;
      JLabel mLabel = new JLabel(
          "<html><font size='2' color='gray'>" + timeRange + "</font><br>" + textHtml + "</html>");
      mLabel.setForeground(m.textColor);

      JPanel leftP = new JPanel(new FlowLayout(FlowLayout.LEFT));
      leftP.add(doneCB);
      leftP.add(mLabel);

      // 編集・削除ボタン
      JPanel btnP = new JPanel(new FlowLayout(FlowLayout.RIGHT));
      JButton editBtn = new JButton("編");
      editBtn.addActionListener(e -> {
        addNewMemoDialog(date, m);
        updateCalendar(); // カレンダーを更新
        showDetailWindow(date); // 詳細画面を更新
      });
      JButton delBtn = new JButton("×");
      delBtn.addActionListener(e -> {
        String[] opts = {"この日だけ消す", "完全に消す", "キャンセル"};
        int sel = JOptionPane.showOptionDialog(frame, "削除", "確認", 0, JOptionPane.QUESTION_MESSAGE,
            null, opts, opts[0]);
        if (sel == 0) {
          if (m.hiddenDates == null)
            m.hiddenDates = new HashSet<>();
          m.hiddenDates.add(dateKey);
        } else if (sel == 1) {
          memoMap.values().forEach(list -> list.remove(m));
        } else
          return;
        saveData();
        updateCalendar();
        showDetailWindow(date);
      });

      btnP.add(editBtn);
      btnP.add(delBtn);
      mP.add(leftP, BorderLayout.CENTER);
      mP.add(btnP, BorderLayout.EAST);
      content.add(mP);
      content.add(Box.createVerticalStrut(5));
    }

    // 予定追加ボタン
    JButton addBtn = new JButton("+ 新規予定を追加");
    addBtn.addActionListener(e -> {
      addNewMemoDialog(date, null);
      updateCalendar();
      showDetailWindow(date);
    });

    // 最後に右側パネルへ追加してリフレッシュ
    rightPanel.add(new JScrollPane(content), BorderLayout.CENTER);
    rightPanel.add(addBtn, BorderLayout.SOUTH);
    rightPanel.revalidate();
    rightPanel.repaint();
  }

  static void addNewMemoDialog(LocalDate date, Memo existingMemo) {
    // 1. パネルの作成
    JPanel p = new JPanel(new GridLayout(0, 2, 5, 5));
    Font commonFont = new Font(Font.SANS_SERIF, Font.PLAIN, 16);

    // 3. 各入力コンポーネントの作成
    JTextField t = new JTextField(existingMemo != null ? existingMemo.text : "");
    t.setFont(commonFont);

    JTextField startF = new JTextField(existingMemo != null ? existingMemo.startTime : "10:00");
    startF.setFont(commonFont);

    JTextField endF = new JTextField(existingMemo != null ? existingMemo.endTime : "11:00");
    endF.setFont(commonFont);

    JComboBox<String> repBox = new JComboBox<>(new String[] {"なし", "毎月", "毎年"});
    repBox.setFont(commonFont);
    if (existingMemo != null)
      repBox.setSelectedItem(existingMemo.repeat);

    JCheckBox alarmCB = new JCheckBox("通知ON", existingMemo != null ? existingMemo.alarm : false);
    alarmCB.setFont(commonFont);

    final Color[] selCol = {existingMemo != null ? existingMemo.textColor : Color.BLUE};
    JButton colorBtn = new JButton("色選択");
    colorBtn.setFont(commonFont);
    colorBtn.setForeground(selCol[0]);
    colorBtn.addActionListener(e -> {
      Color c = JColorChooser.showDialog(frame, "色を選択", selCol[0]);
      if (c != null) {
        selCol[0] = c;
        colorBtn.setForeground(c);
      }
    });

    // --- ★ここを追加：通知音選択ボタン ---
    final String[] selectedWav = {existingMemo != null ? existingMemo.wavPath : ""};
    JButton soundBtn = new JButton(selectedWav[0].isEmpty() ? "音選択" : "音:設定済");
    soundBtn.setFont(commonFont);
    soundBtn.addActionListener(e -> {
      JFileChooser fc = new JFileChooser();
      if (fc.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
        selectedWav[0] = fc.getSelectedFile().getAbsolutePath();
        soundBtn.setText("音:選択済");
      }
    });

    // 5. パネルに順番に追加
    p.add(new JLabel("内容:"));
    p.add(t);
    p.add(new JLabel("開始:"));
    p.add(startF);
    p.add(new JLabel("終了:"));
    p.add(endF);
    p.add(new JLabel("繰返:"));
    p.add(repBox);
    p.add(new JLabel("カラー:"));
    p.add(colorBtn);
    p.add(new JLabel("通知音:"));
    p.add(soundBtn); // ★追加
    p.add(new JLabel("通知:"));
    p.add(alarmCB);

    // 6. ダイアログの表示と保存処理
    if (JOptionPane.showConfirmDialog(frame, p, "予定の設定",
        JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
      if (existingMemo != null) {
        if (memoMap.containsKey(date.toString())) {
          memoMap.get(date.toString()).remove(existingMemo);
        }
      }

      memoMap.putIfAbsent(date.toString(), new ArrayList<>());
      memoMap.get(date.toString())
          .add(new Memo(t.getText(), Color.WHITE, Color.BLACK, selCol[0],
              (String) repBox.getSelectedItem(), startF.getText(), endF.getText(),
              alarmCB.isSelected(), selectedWav[0] // ★ここを "" から selectedWav[0] に変更
          ));

      saveData();
      updateCalendar();
      showDetailWindow(date);
    }
  }

  // --- 祝日計算ロジック ---
  static String getHolidayName(LocalDate d) {
    String name = getPureHolidayName(d);
    if (name != null)
      return name;
    if (d.getDayOfWeek().getValue() != 7) {
      LocalDate c = d.minusDays(1);
      while (getPureHolidayName(c) != null) {
        if (c.getDayOfWeek().getValue() == 7)
          return "振替休日";
        c = c.minusDays(1);
      }
    }
    if (getPureHolidayName(d.minusDays(1)) != null && getPureHolidayName(d.plusDays(1)) != null)
      return "国民の休日";
    return null;
  }

  static String getPureHolidayName(LocalDate d) {
    int y = d.getYear(), m = d.getMonthValue(), day = d.getDayOfMonth(),
        w = d.getDayOfWeek().getValue();
    if (m == 1 && day == 1)
      return "元日";
    if (m == 1 && w == 1 && day >= 8 && day <= 14)
      return "成人の日";
    if (m == 2 && day == 11)
      return "建国記念";
    if (m == 2 && day == 23)
      return "天皇誕生日";
    if (m == 3 && day == (int) (20.84 + 0.24 * (y - 1980) - (y - 1980) / 4))
      return "春分の日";
    if (m == 4 && day == 29)
      return "昭和の日";
    if (m == 5 && day == 3)
      return "憲法記念日";
    if (m == 5 && day == 4)
      return "みどりの日";
    if (m == 5 && day == 5)
      return "こどもの日";
    if (m == 7 && w == 1 && day >= 15 && day <= 21)
      return "海の日";
    if (m == 8 && day == 11)
      return "山の日";
    if (m == 9 && w == 1 && day >= 15 && day <= 21)
      return "敬老の日";
    if (m == 9 && day == (int) (23.24 + 0.24 * (y - 1980) - (y - 1980) / 4))
      return "秋分の日";
    if (m == 10 && w == 1 && day >= 8 && day <= 14)
      return "スポーツの日";
    if (m == 11 && day == 3)
      return "文化の日";
    if (m == 11 && day == 23)
      return "勤労感謝";
    return null;
  }

  static List<Memo> getMemosForDate(LocalDate date) {
    List<Memo> list = new ArrayList<>();

    // 1. その日ぴったりのメモをMapから取得
    if (memoMap.containsKey(date.toString())) {
      list.addAll(memoMap.get(date.toString()));
    }

    // 2. 繰り返し設定（毎月・毎年など）があるメモを探して追加
    for (Map.Entry<String, List<Memo>> entry : memoMap.entrySet()) {
      // メモが最初に登録された日
      LocalDate origin = LocalDate.parse(entry.getKey());

      for (Memo m : entry.getValue()) {
        // 同じ日ならすでに追加済みなのでスキップ
        if (entry.getKey().equals(date.toString()))
          continue;

        // 「毎月」かつ「日が一致」
        if (m.repeat.equals("毎月") && origin.getDayOfMonth() == date.getDayOfMonth()) {
          if (!list.contains(m))
            list.add(m);
        }
        // 「毎年」かつ「月と日が一致」
        else if (m.repeat.equals("毎年") && origin.getMonthValue() == date.getMonthValue()
            && origin.getDayOfMonth() == date.getDayOfMonth()) {
          if (!list.contains(m))
            list.add(m);
        }
      }
    }
    return list;
  }

  static void fetchWeatherData(String areaCode) {
    new Thread(() -> {
      try {
        String url3day = "https://www.jma.go.jp/bosai/forecast/data/forecast/" + areaCode + ".json";
        String urlWeekly = "https://www.jma.go.jp/bosai/forecast/data/forecast/"
            + areaCode.substring(0, 2) + "0000.json";
        Map<String, String> tempCache = new HashMap<>();

        for (String urlStr : new String[] {url3day, urlWeekly}) {
          URL url = new URL(urlStr);
          HttpURLConnection conn = (HttpURLConnection) url.openConnection();
          BufferedReader rd =
              new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
          StringBuilder sb = new StringBuilder();
          String line;
          while ((line = rd.readLine()) != null)
            sb.append(line);
          rd.close();

          String json = sb.toString();
          String[] parts = json.split("\\{");
          String lastTimes = "";

          for (String p : parts) {
            // 日付の取得
            if (p.contains("\"timeDefines\":[")) {
              lastTimes = p.substring(p.indexOf("[") + 1, p.indexOf("]")).replace("\"", "");
            }

            // データの種類を特定（天気・降水確率・気温）
            String type = "";
            if (p.contains("\"weatherCodes\":[") || p.contains("\"weathers\":["))
              type = "W";
            else if (p.contains("\"pops\":["))
              type = "P";
            else if (p.contains("\"temps\":["))
              type = "T";

            if (!type.isEmpty() && !lastTimes.isEmpty()) {
              String[] tArr = lastTimes.split(",");
              String valPart = p.substring(p.indexOf("[") + 1, p.indexOf("]")).replace("\"", "");
              String[] vArr = valPart.split(",");

              for (int i = 0; i < Math.min(tArr.length, vArr.length); i++) {
                String dateKey = tArr[i].trim().substring(0, 10);
                String value = vArr[i].trim();
                if (value.isEmpty() || value.equals("null"))
                  continue;

                String currentData = tempCache.getOrDefault(dateKey, "");
                if (type.equals("W")) {
                  tempCache.put(dateKey,
                      convertCodeToName(value) + (currentData.contains("/")
                          ? currentData.substring(currentData.indexOf("/"))
                          : ""));
                } else if (type.equals("P")) {
                  if (!currentData.contains("%"))
                    tempCache.put(dateKey, currentData + " " + value + "%");
                } else if (type.equals("T")) {
                  if (!currentData.contains("℃"))
                    tempCache.put(dateKey, currentData + " " + value + "℃");
                }
              }
            }
          }
        }

        SwingUtilities.invokeLater(() -> {
          weatherCache.clear();
          weatherCache.putAll(tempCache);
          updateCalendar();
        });
      } catch (Exception e) {
        e.printStackTrace();
      }
    }).start();
  } // ★ ここで fetchWeatherData が終わる

//天気コードを名前に変換する補助関数
 static String convertCodeToName(String code) {
   if (code.startsWith("1"))
     return "晴れ";
   if (code.startsWith("2"))
     return "くもり";
   if (code.startsWith("3") || code.startsWith("4"))
     return "雨";
   if (code.startsWith("5") || code.startsWith("6") || code.startsWith("7"))
     return "雪";
   // すでに「晴れ」などの文字が入っている場合
   if (code.contains("晴"))
     return "晴れ";
   if (code.contains("曇") || code.contains("くもり"))
     return "くもり";
   if (code.contains("雨"))
     return "雨";
   if (code.contains("雪"))
     return "雪";
   return code;
 }

 static String getWeatherIcon(String info) {
   if (info.contains("晴"))
     return "☀️";
   if (info.contains("くもり") || info.contains("曇"))
     return "☁️";
   if (info.contains("雨"))
     return "☂️";
   if (info.contains("雪"))
     return "❄️";
   return "✨";
 }

  
  // スライド移動とドラッグ＆ドロップの統合制御
  static void setupSlideAndDragListener() {
    MouseAdapter ma = new MouseAdapter() {
      int startX;

      @Override
      public void mousePressed(MouseEvent e) {
        startX = e.getX();
      }

      @Override
      public void mouseReleased(MouseEvent e) {
        // ドラッグ中の予定がある場合
        if (draggingMemo != null) {
          frame.setCursor(Cursor.getDefaultCursor());

          // 指を離した場所にあるコンポーネントを探す
          Point p = SwingUtilities.convertPoint(calendarPanel, e.getPoint(), calendarPanel);
          Component c = calendarPanel.getComponentAt(p);

          if (c instanceof JButton && c.getName() != null) {
            String targetDate = c.getName();

            if (!targetDate.equals(dragSourceDate)) {
              // --- データの引っ越し処理 ---
              // 1. 元の日付から削除
              if (memoMap.containsKey(dragSourceDate)) {
                memoMap.get(dragSourceDate).remove(draggingMemo);
              }
              // 2. 新しい日付に追加
              memoMap.putIfAbsent(targetDate, new ArrayList<>());
              memoMap.get(targetDate).add(draggingMemo);

              saveData();
              updateCalendar();
              JOptionPane.showMessageDialog(frame, "予定を " + targetDate + " へ移動しました");
            }
          }
        }
        // スライドによる月移動（左右100px以上の移動）
        int diffX = e.getX() - startX;
        if (Math.abs(diffX) > 100 && draggingMemo == null) {
          if (diffX > 0)
            displayDate = displayDate.minusMonths(1);
          else
            displayDate = displayDate.plusMonths(1);
          updateCalendar();
        }
        // リセット
        draggingMemo = null;
        dragSourceDate = null;
      }
    };

    calendarPanel.addMouseListener(ma);
  }

  static void showSearchDialog() {
    JTextField searchField = new JTextField();
    searchField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16)); // モバイル対応フォント

    Object[] message = {"検索キーワード:", searchField};
    int option = JOptionPane.showConfirmDialog(frame, message, "検索", JOptionPane.OK_CANCEL_OPTION);

    if (option != JOptionPane.OK_OPTION)
      return;
    String query = searchField.getText().trim();
    if (query.isEmpty())
      return;

    // --- ここから「1つなら移動、複数なら選択」のロジック ---
    List<String> foundDates = new ArrayList<>();
    List<String> displayStrings = new ArrayList<>();

    for (Map.Entry<String, List<Memo>> entry : memoMap.entrySet()) {
      for (Memo m : entry.getValue()) {
        if (m.text.contains(query)) {
          foundDates.add(entry.getKey());
          displayStrings.add(entry.getKey() + " : " + m.text);
        }
      }
    }

    if (foundDates.isEmpty()) {
      JOptionPane.showMessageDialog(frame, "見つかりませんでした");
    } else if (foundDates.size() == 1) {
      jumpToDate(foundDates.get(0)); // 1件なら即移動
    } else {
      // 複数ある場合はリスト表示（ここもフォント指定）
      JList<String> list = new JList<>(displayStrings.toArray(new String[0]));
      list.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
      JOptionPane.showMessageDialog(frame, new JScrollPane(list), "複数ヒットしました",
          JOptionPane.PLAIN_MESSAGE);
      // ※モバイルだと選択操作が難しい場合があるため、簡易的な表示にしています
    }
  }

  static void jumpToDate(String dateStr) {
    try {
      LocalDate target = LocalDate.parse(dateStr);
      displayDate = target.withDayOfMonth(1); // カレンダーをその月に切り替え
      updateCalendar(); // カレンダーの表示を更新
      showDetailWindow(target); // その日の詳細パネルを開く
    } catch (Exception e) {
      JOptionPane.showMessageDialog(frame, "日付の移動に失敗しました。");
    }
  }

  static void exportToCSV() {
    // 1. 出力範囲の選択
    String[] options = {"表示中の月のみ", "すべての予定", "キャンセル"};
    int selection = JOptionPane.showOptionDialog(frame, "どの範囲の予定を書き出しますか？", "CSV出力設定",
        JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);

    if (selection == 2 || selection == -1)
      return;

    // 2. 保存場所の選択
    JFileChooser fc = new JFileChooser();
    fc.setDialogTitle("CSVファイルの保存場所を選択");
    fc.setSelectedFile(new File("カレンダーのメモ.csv"));

    if (fc.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
      File saveFile = fc.getSelectedFile();

      // --- ★ここから：上書きチェックの追加 ---
      if (saveFile.exists()) {
        int overwrite = JOptionPane.showConfirmDialog(frame, "同じ名前のファイルが既に存在します。\n上書きしますか？",
            "上書き確認", JOptionPane.YES_NO_CANCEL_OPTION);

        if (overwrite == JOptionPane.NO_OPTION) {
          // 「いいえ」なら、もう一度ファイル選択画面を開き直す（再帰呼び出し）
          exportToCSV();
          return;
        } else if (overwrite == JOptionPane.CANCEL_OPTION
            || overwrite == JOptionPane.CLOSED_OPTION) {
          return; // キャンセル
        }
        // 「はい」ならそのまま下の処理（保存）へ進む
      }
      // --- ★ここまで ---

      try (PrintWriter pw = new PrintWriter(
          new OutputStreamWriter(new java.io.FileOutputStream(saveFile), "UTF-8"))) {

        pw.println("日付,内容,開始時間,終了時間,繰り返し");

        TreeMap<String, List<Memo>> sortedMap = new TreeMap<>(memoMap);
        String currentYearMonth = displayDate.toString().substring(0, 7);

        sortedMap.forEach((date, list) -> {
          if (selection == 1 || date.startsWith(currentYearMonth)) {
            for (Memo m : list) {
              String cleanText = m.text.replace(",", " ");
              pw.println(
                  date + "," + cleanText + "," + m.startTime + "," + m.endTime + "," + m.repeat);
            }
          }
        });

        JOptionPane.showMessageDialog(frame, "保存が完了しました！");

      } catch (Exception e) {
        e.printStackTrace();
        JOptionPane.showMessageDialog(frame, "エラー: " + e.getMessage());
      }
    }
  }

  // --- データの保存 ---
  static void saveData() {
    try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(SAVE_FILE))) {
      if (currentRoom != null) {
        // ★ 今の編集内容をルームオブジェクトに上書き
        currentRoom.memoMap = new HashMap<>(memoMap);
        currentRoom.monthImages = new HashMap<>(monthImages);
        currentRoom.monthOpacities = new HashMap<>(monthOpacities);
      }

      oos.writeObject(savedRooms);
      oos.writeObject(currentRoom);
      oos.flush();

      // ★ ここに追加！ ★
      // パソコンへの保存が終わったら、クラウドにも送信する
      syncToServer(); 

    } catch (IOException e) {
      e.printStackTrace();
    }
  }

  // --- データの読み込み ---
  @SuppressWarnings("unchecked")
  static void loadData() {
    File file = new File(SAVE_FILE);

    // ファイルがない場合はリストを初期化して終了
    if (!file.exists()) {
      savedRooms = new ArrayList<>();
      currentRoom = null;
      return;
    }

    try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
      // 1. ルームのリストを読み込む
      savedRooms = (List<Room>) ois.readObject();
      // 2. 最後に使っていたルームを読み込む
      currentRoom = (Room) ois.readObject();

      if (currentRoom != null) {
        // ★ 保存されていたルームのデータをカレンダー変数に同期
        memoMap = currentRoom.memoMap;
        monthImages = currentRoom.monthImages;
        monthOpacities = currentRoom.monthOpacities;
      } else {
        // ルームが空なら変数を真っさらにする
        memoMap = new HashMap<>();
        monthImages = new HashMap<>();
        monthOpacities = new HashMap<>();
      }
    } catch (Exception e) {
      // エラー（古いデータ形式など）が起きたら真っさらな状態で始める
      System.out.println("データの読み込みに失敗したため、初期化します。");
      savedRooms = new ArrayList<>();
      currentRoom = null;
    }
  }
}

