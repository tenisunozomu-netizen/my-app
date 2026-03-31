import 'package:flutter/material.dart';
import 'package:intl/intl.dart';
import 'package:cloud_firestore/cloud_firestore.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:image_picker/image_picker.dart';
import 'dart:convert';
import 'dart:async';

void main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp(
    options: const FirebaseOptions(
      apiKey: "AIzaSyDDEB3egbgg-znYB0SGjup319fmGgaKehk",
      authDomain: "my-calendar-app-576ba.firebaseapp.com",
      projectId: "my-calendar-app-576ba",
      storageBucket: "my-calendar-app-576ba.firebasestorage.app",
      messagingSenderId: "51293550054",
      appId: "1:51293550054:web:b26c30ba83c725b337d227",
    ),
  );
  runApp(const UltimateCalendarApp());
}

class UltimateCalendarApp extends StatelessWidget {
  const UltimateCalendarApp({super.key});
  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: ThemeData.dark().copyWith(scaffoldBackgroundColor: Colors.black),
      home: const CalendarPage(),
    );
  }
}

class CalendarPage extends StatefulWidget {
  const CalendarPage({super.key});
  @override
  _CalendarPageState createState() => _CalendarPageState();
}

class _CalendarPageState extends State<CalendarPage> {
  DateTime focusedDay = DateTime.now();
  late PageController _pageController;
  String familyID = "";
  String familyPW = "";
  List<Map<String, String>> savedSpaces = [];
  final List<Color> palette = [Colors.blueAccent, Colors.redAccent, Colors.greenAccent, Colors.orangeAccent, Colors.pinkAccent, Colors.purpleAccent, Colors.white, Colors.cyanAccent];

   final Map<String, String> holidays = {'01-01':'元旦','01-13':'成人の日','02-11':'建国記念','02-23':'天皇誕生日','02-24':'振替休日','03-20':'春分の日','04-29':'昭和の日','05-03':'憲法記念','05-04':'みどり','05-05':'こども','07-21':'海の日','08-11':'山の日','09-15':'敬老の日','09-23':'秋分の日','10-13':'スポーツ','11-03':'文化の日','11-23':'勤労感謝','11-24':'振替休日'};
  final Map<String, String> events = {'02-14':'バレンタイン','03-14':'ホワイトデー','10-31':'ハロウィン','12-24':'クリスマスイブ','12-25':'クリスマス'};


  @override
  void initState() {
    super.initState();
    _pageController = PageController(initialPage: 1200);
    _loadSettings();
  }

  // --- 💾 ログイン・スペース管理 ---
  void _loadSettings() async {
    final prefs = await SharedPreferences.getInstance();
    String? raw = prefs.getString('saved_spaces');
    if (raw != null) {
      setState(() {
        savedSpaces = List<Map<String, String>>.from(json.decode(raw).map((i) => Map<String, String>.from(i)));
        if (savedSpaces.isNotEmpty) {
          familyID = savedSpaces.first['fid']!;
          familyPW = savedSpaces.first['fpw']!;
        }
      });
    }
    if (familyID.isEmpty) Future.delayed(Duration.zero, _showSecurityEntry);
  }

  void _saveSpaces() async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('saved_spaces', json.encode(savedSpaces));
  }

  @override
  Widget build(BuildContext context) {
    if (familyID.isEmpty) return const Scaffold(body: Center(child: CircularProgressIndicator()));
    String imgKey = "${focusedDay.year}-${focusedDay.month}";

    return StreamBuilder<DocumentSnapshot>(
      stream: FirebaseFirestore.instance.collection('settings').doc(familyID).snapshots(),
      builder: (context, setSnap) {
        String font = (setSnap.hasData && setSnap.data!.exists) ? setSnap.data!['font'] ?? 'Roboto' : 'Roboto';

        return Theme(
          data: ThemeData(fontFamily: font, brightness: Brightness.dark),
          child: Scaffold(
            extendBodyBehindAppBar: true,
            appBar: AppBar(
              backgroundColor: Colors.black54, elevation: 0,
              leading: IconButton(icon: const Icon(Icons.grid_view_rounded), onPressed: _showWorkspaceMenu),
              title: InkWell(
                onTap: _showYMSelection,
                child: Column(children: [
                  Text("${focusedDay.year}年 ${focusedDay.month}月 ▼", style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
                  Text("🏠 $familyID", style: const TextStyle(fontSize: 10, color: Colors.blueAccent)),
                ]),
              ),
              actions: [
                StreamBuilder<QuerySnapshot>(
                  stream: FirebaseFirestore.instance.collection('presence').where('fid', isEqualTo: familyID).snapshots(),
                  builder: (c, s) => Center(child: Text("👥 ${s.data?.docs.length ?? 0}人 "))),
                IconButton(icon: const Icon(Icons.photo_library), onPressed: _manageBackgrounds),
                IconButton(icon: const Icon(Icons.settings), onPressed: _showFontPicker),
              ],
            ),
            body: Stack(children: [
              _buildBackgroundLayer(imgKey),
              if (focusedDay.month == 12) _buildSnowEffect(),
              SafeArea(child: Column(children: [
                _buildWeekHeader(),
                Expanded(child: PageView.builder(
                  controller: _pageController,
                  onPageChanged: (i) => setState(() => focusedDay = DateTime(DateTime.now().year, DateTime.now().month + (i - 1200))),
                  itemBuilder: (c, i) => _buildGrid(DateTime(DateTime.now().year, DateTime.now().month + (i - 1200))),
                )),
                _buildBottomBar(),
              ])),
            ]),
          ),
        );
      },
    );
  }

  // --- 🖼️ 背景画像一括管理 (削除・判別) ---
  void _manageBackgrounds() {
    Set<int> selectedMonths = {};
    int targetYear = focusedDay.year;

    showModalBottomSheet(
      context: context, isScrollControlled: true, backgroundColor: Colors.grey[900],
      builder: (c) => StatefulBuilder(builder: (c, setM) => Container(
        height: MediaQuery.of(context).size.height * 0.8, padding: const EdgeInsets.all(16),
        child: Column(children: [
          Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
            Text("$targetYear年の画像管理", style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
            if (selectedMonths.isNotEmpty) 
              IconButton(icon: const Icon(Icons.delete_forever, color: Colors.red), onPressed: () async {
                for (var m in selectedMonths) await FirebaseFirestore.instance.collection('backgrounds').doc("${familyID}_$targetYear-$m").delete();
                setM(() => selectedMonths.clear());
              }),
            ElevatedButton.icon(onPressed: _uploadCustomImage, icon: const Icon(Icons.add_a_photo), label: const Text("背景追加")),
          ]),
          const Divider(),
          Expanded(child: GridView.builder(
            gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: 3, childAspectRatio: 0.8),
            itemCount: 12,
            itemBuilder: (c, i) {
              int m = i + 1;
              return StreamBuilder<DocumentSnapshot>(
                stream: FirebaseFirestore.instance.collection('backgrounds').doc("${familyID}_$targetYear-$m").snapshots(),
                builder: (c, s) {
                  bool hasImg = s.hasData && s.data!.exists;
                  bool isSel = selectedMonths.contains(m);
                  return GestureDetector(
                    onTap: () => setM(() => isSel ? selectedMonths.remove(m) : (hasImg ? selectedMonths.add(m) : null)),
                    child: Card(
                      color: isSel ? Colors.red.withOpacity(0.3) : (hasImg ? Colors.blue.withOpacity(0.1) : Colors.white10),
                      child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                        Text("$m月"),
                        Icon(hasImg ? Icons.image : Icons.no_photography, color: hasImg ? Colors.blueAccent : Colors.white24),
                        if (hasImg) const Text("画像あり", style: TextStyle(fontSize: 9, color: Colors.blueAccent)),
                        if (isSel) const Icon(Icons.check_circle, color: Colors.red, size: 20),
                      ]),
                    ),
                  );
                },
              );
            },
          )),
        ]),
      )),
    );
  }

  // --- 📝 予定の作成・編集 (即時反映) ---
  void _showDetail(DateTime date) {
    String dK = DateFormat('yyyy-MM-dd').format(date);
    showModalBottomSheet(context: context, isScrollControlled: true, backgroundColor: Colors.grey[900], builder: (c) => Container(
      height: MediaQuery.of(context).size.height * 0.75, padding: const EdgeInsets.all(16),
      child: StreamBuilder<QuerySnapshot>(
        stream: FirebaseFirestore.instance.collection('schedules').where('fid', isEqualTo: familyID).snapshots(),
        builder: (c, snap) {
          var docs = (snap.data?.docs ?? []).where((doc) {
            var data = doc.data() as Map;
            return data['date'] == dK || (data['rep'] == 'month' && data['dayOnly'] == date.day) || (data['rep'] == 'year' && data['mDay'] == DateFormat('MM-dd').format(date));
          }).toList();
          return Column(children: [
            Text(DateFormat('yyyy/MM/dd').format(date), style: const TextStyle(fontSize: 22, fontWeight: FontWeight.bold)),
            const Divider(),
            Expanded(child: ListView.builder(itemCount: docs.length, itemBuilder: (c, i) {
              var d = docs[i]; var data = d.data() as Map;
              return Card(child: ListTile(
                leading: Checkbox(value: data['done']??false, onChanged: (v)=>d.reference.update({'done':v})),
                title: Text("[${data['time']}] ${data['text']}", style: TextStyle(color: Color(data['color']), decoration: data['done']==true?TextDecoration.lineThrough:null)),
                trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                  IconButton(icon: const Icon(Icons.edit), onPressed: () => _addDialog(date, doc: d)),
                  IconButton(icon: const Icon(Icons.delete, color: Colors.red), onPressed: () => d.reference.delete()),
                ]),
              ));
            })),
            ElevatedButton(onPressed: () => _addDialog(date), child: const Text("＋ 予定を追加")),
          ]);
        },
      ),
    ));
  }

  void _addDialog(DateTime date, {QueryDocumentSnapshot? doc}) {
    final data = doc?.data() as Map?;
    final ctrl = TextEditingController(text: data?['text'] ?? "");
    String timeS = data?['time']?.split('-')[0] ?? "09:00", rep = data?['rep'] ?? 'none', apply = data?['apply'] ?? 'text';
    int color = data?['color'] ?? palette.first.value;

    showDialog(context: context, builder: (c) => StatefulBuilder(builder: (c, setD) => AlertDialog(
      title: Text(doc == null ? "予定の作成" : "予定の編集"),
      content: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, children: [
        TextField(controller: ctrl, decoration: const InputDecoration(labelText: "内容")),
        DropdownButton<String>(value: timeS, isExpanded: true, items: List.generate(24, (i)=>"${i.toString().padLeft(2,'0')}:00").map((t)=>DropdownMenuItem(value:t,child:Text("開始 $t"))).toList(), onChanged: (v)=>setD(()=>timeS=v!)),
        DropdownButton<String>(value: rep, isExpanded: true, items: const [DropdownMenuItem(value:'none',child:Text("一度のみ")),DropdownMenuItem(value:'month',child:Text("毎月")),DropdownMenuItem(value:'year',child:Text("毎年"))], onChanged: (v)=>setD(()=>rep=v!)),
        const Text("色を反映させる場所:"),
        DropdownButton<String>(value: apply, isExpanded: true, items: const [DropdownMenuItem(value:'num',child:Text("日付数字")),DropdownMenuItem(value:'text',child:Text("文字のみ")),DropdownMenuItem(value:'both',child:Text("両方"))], onChanged: (v)=>setD(()=>apply=v!)),
        Wrap(spacing: 8, children: palette.map((col)=>GestureDetector(onTap: ()=>setD(()=>color=col.value), child: Container(width:28,height:28,decoration: BoxDecoration(color: col, shape: BoxShape.circle, border: Border.all(color: color==col.value?Colors.white:Colors.transparent, width: 2))))).toList()),
      ])),
      actions: [ElevatedButton(onPressed: () {
        final p = {'fid': familyID, 'text': ctrl.text, 'time': "$timeS", 'color': color, 'rep': rep, 'apply': apply, 'date': DateFormat('yyyy-MM-dd').format(date), 'mDay': DateFormat('MM-dd').format(date), 'dayOnly': date.day, 'done': false};
        doc == null ? FirebaseFirestore.instance.collection('schedules').add(p) : doc.reference.update(p);
        Navigator.pop(c);
      }, child: const Text("保存"))],
    )));
  }

  // --- 🎨 共通UIパーツ ---
  Widget _buildBackgroundLayer(String key) {
    return StreamBuilder<DocumentSnapshot>(
      stream: FirebaseFirestore.instance.collection('backgrounds').doc("${familyID}_$key").snapshots(),
      builder: (c, s) {
        if (!s.hasData || !s.data!.exists) return Container(color: Colors.black);
        return Container(decoration: BoxDecoration(image: DecorationImage(image: MemoryImage(base64Decode(s.data!['image'])), fit: BoxFit.cover, opacity: 0.5)));
      },
    );
  }

  Widget _buildGrid(DateTime month) {
    int days = DateTime(month.year, month.month + 1, 0).day;
    int offset = DateTime(month.year, month.month, 1).weekday % 7;
    bool is6Rows = (days + offset) > 35;

    return GridView.builder(
      padding: EdgeInsets.zero, physics: const NeverScrollableScrollPhysics(),
      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: 7, childAspectRatio: is6Rows ? 0.65 : 0.8),
      itemCount: days + offset,
      itemBuilder: (context, index) {
        if (index < offset) return Container();
        DateTime d = DateTime(month.year, month.month, index - offset + 1);
        String dK = DateFormat('yyyy-MM-dd').format(d), mK = DateFormat('MM-dd').format(d);
        bool isToday = DateFormat('yyyy-MM-dd').format(DateTime.now()) == dK;
        Color numC = (holidays.containsKey(mK) || d.weekday == 7) ? Colors.red : (d.weekday == 6 ? Colors.blue : Colors.white);

        return StreamBuilder<QuerySnapshot>(
          stream: FirebaseFirestore.instance.collection('schedules').where('fid', isEqualTo: familyID).snapshots(),
          builder: (context, snap) {
            var items = (snap.data?.docs ?? []).where((doc) {
              var data = doc.data() as Map;
              if (data['rep'] == 'year') return data['mDay'] == mK;
              if (data['rep'] == 'month') return data['dayOnly'] == d.day;
              return data['date'] == dK;
            }).toList();

            for (var item in items) {
              var data = item.data() as Map;
              if (data['apply'] == 'num' || data['apply'] == 'both') numC = Color(data['color']);
            }

            return GestureDetector(
              onTap: () => _showDetail(d),
              child: Container(
                decoration: BoxDecoration(
                  border: Border.all(color: isToday ? Colors.blueAccent : Colors.white10, width: isToday ? 2.5 : 0.5),
                  color: isToday ? Colors.blueAccent.withOpacity(0.2) : Colors.transparent,
                ),
                child: Column(children: [
                  Text("${d.day}", style: TextStyle(fontSize: 18, color: numC, fontWeight: FontWeight.bold)),
                  if (holidays.containsKey(mK)) Text(holidays[mK]!, style: const TextStyle(fontSize: 7, color: Colors.redAccent), maxLines: 1),
                  if (events.containsKey(mK)) Text(events[mK]!, style: const TextStyle(fontSize: 7, color: Colors.orangeAccent), maxLines: 1),
                  Expanded(child: ListView(padding: EdgeInsets.zero, children: items.map((doc) {
                    var data = doc.data() as Map;
                    Color txtC = (data['apply'] == 'text' || data['apply'] == 'both') ? Color(data['color']) : Colors.white;
                    return Text("${data['done']==true?'✅':''}${data['text']}", style: TextStyle(fontSize: 8, color: txtC, decoration: data['done']==true?TextDecoration.lineThrough:null), maxLines: 1);
                  }).toList())),
                ]),
              ),
            );
          },
        );
      },
    );
  }

  // 背景画像追加（年月指定）
  void _uploadCustomImage() async {
    final img = await ImagePicker().pickImage(source: ImageSource.gallery, imageQuality: 25);
    if (img == null) return;
    String base64 = base64Encode(await img.readAsBytes());
    int y = focusedDay.year, m = focusedDay.month;
    showDialog(context: context, builder: (c) => AlertDialog(
      title: const Text("設定する年月"),
      content: Row(children: [
        Expanded(child: ListWheelScrollView(itemExtent: 40, onSelectedItemChanged: (i)=>y=2024+i, children: List.generate(10, (i)=>Center(child: Text("${2024+i}年"))))),
        Expanded(child: ListWheelScrollView(itemExtent: 40, onSelectedItemChanged: (i)=>m=i+1, children: List.generate(12, (i)=>Center(child: Text("${i+1}月"))))),
      ]),
      actions: [ElevatedButton(onPressed: () {
        FirebaseFirestore.instance.collection('backgrounds').doc("${familyID}_$y-$m").set({'image': base64});
        Navigator.pop(c); Navigator.pop(context);
      }, child: const Text("保存"))],
    ));
  }

  void _showWorkspaceMenu() {
    showModalBottomSheet(context: context, backgroundColor: Colors.grey[900], builder: (c) => Column(children: [
      const Padding(padding: EdgeInsets.all(16), child: Text("📺 スペース管理", style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold))),
      Expanded(child: ListView.builder(itemCount: savedSpaces.length, itemBuilder: (c, i) => ListTile(
        leading: const Icon(Icons.door_front_door),
        title: Text(savedSpaces[i]['fid']!),
        onTap: () { setState(() { familyID = savedSpaces[i]['fid']!; familyPW = savedSpaces[i]['fpw']!; }); Navigator.pop(c); },
      ))),
      ElevatedButton(onPressed: _showSecurityEntry, child: const Text("+ 追加")),
    ]));
  }

  void _showSecurityEntry() {
    final idC = TextEditingController(), pwC = TextEditingController();
    showDialog(context: context, barrierDismissible: false, builder: (c) => AlertDialog(
      title: const Text("🛡️ 二重セキュリティ"),
      content: Column(mainAxisSize: MainAxisSize.min, children: [TextField(controller: idC, decoration: const InputDecoration(labelText: "合言葉")), TextField(controller: pwC, decoration: const InputDecoration(labelText: "パスワード"))]),
      actions: [ElevatedButton(onPressed: () {
        setState(() { savedSpaces.add({'fid': idC.text, 'fpw': pwC.text}); familyID = idC.text; }); _saveSpaces(); Navigator.pop(c);
      }, child: const Text("入室"))],
    ));
  }

  void _showYMSelection() {
    int y = focusedDay.year, m = focusedDay.month;
    showModalBottomSheet(context: context, builder: (c) => Container(height: 250, child: Column(children: [
      Expanded(child: Row(children: [
        Expanded(child: ListWheelScrollView(itemExtent: 40, onSelectedItemChanged: (i)=>y=2020+i, children: List.generate(20, (i)=>Center(child: Text("${2020+i}年"))))),
        Expanded(child: ListWheelScrollView(itemExtent: 40, onSelectedItemChanged: (i)=>m=i+1, children: List.generate(12, (i)=>Center(child: Text("${i+1}月"))))),
      ])),
      ElevatedButton(onPressed: () { _pageController.jumpToPage(1200 + (y-DateTime.now().year)*12 + (m-DateTime.now().month)); Navigator.pop(c); }, child: const Text("移動"))
    ])));
  }

  void _showFontPicker() {
    final fonts = ['Mochiy Pop One', 'Potta One', 'Roboto', 'Kiwi Maru'];
    showDialog(context: context, builder: (c) => AlertDialog(
      title: const Text("🎨 フォント"),
      content: Column(mainAxisSize: MainAxisSize.min, children: fonts.map((f)=>ListTile(title: Text(f), onTap: () { FirebaseFirestore.instance.collection('settings').doc(familyID).set({'font': f}); Navigator.pop(c); })).toList()),
    ));
  }

  Widget _buildWeekHeader() => Row(children: ["日","月","火","水","木","金","土"].map((w)=>Expanded(child: Center(child: Text(w, style: TextStyle(color: w=="日"?Colors.red:w=="土"?Colors.blue:Colors.white60, fontWeight: FontWeight.bold))))).toList());
  Widget _buildBottomBar() => Container(height: 50, color: Colors.black54, child: Center(child: TextButton.icon(icon: const Icon(Icons.today), label: const Text("今日に戻る"), onPressed: () => _pageController.jumpToPage(1200))));
  Widget _buildSnowEffect() => const IgnorePointer(child: Center(child: Text("❄️", style: TextStyle(fontSize: 100, color: Colors.white10))));
}
