# Mock Walker

[English](README.md) | **繁體中文**

在 OpenStreetMap 地圖上模擬「走路」的 Android 假 GPS app（osmdroid）。可以繞圈、沿著自己畫的路線走、
一筆畫掃過一整塊區域，也能把文字或圖形變成路線來走。手機上其他 app 看到的位置、速度和方向都會跟著變。

- 支援 Android 8.0 以上
- 介面文字是英文，下文提到的按鈕名稱都照 app 上的寫法

---

## 目錄
1. [第一次使用前的設定](#第一次使用前的設定)
2. [畫面介紹](#畫面介紹)
3. [Circle 模式：繞圈走](#circle-模式繞圈走)
4. [Route 模式：沿路線走](#route-模式沿路線走)
5. [Landmark 模式：地標與 favorites](#landmark-模式地標與-favorites)
6. [速度、隨機速度與 GPS 飄移](#速度隨機速度與-gps-飄移)
7. [Profile、匯出與匯入](#profile匯出與匯入)
8. [搜尋、定位與地圖類型](#搜尋定位與地圖類型)
9. [走路中繼續編輯](#走路中繼續編輯)
10. [通知列與背景執行](#通知列與背景執行)
11. [資料儲存](#資料儲存)
12. [常見問題](#常見問題)
13. [開發：建置與檢查](#開發建置與檢查)
14. [運作原理](#運作原理)

---

## 第一次使用前的設定
1. **開啟開發人員選項**：設定 › 關於手機 › 連點「版本號碼」7 次。
2. **選擇模擬位置 app**：設定 › 系統 › 開發人員選項 › 「選取模擬位置應用程式」› **Mock Walker**。
3. **開啟 app 並允許權限**：位置（精確位置）和通知。沒有通知權限也能走，但看不到通知列的狀態和 Stop 按鈕。

沒有完成第 2 步就按 Start，app 會跳出「Mock location unavailable」的說明，按 **Developer options** 可以直接跳到設定頁。

---

## 畫面介紹

```
┌──────────────────────────────────────┐
│ ┌──────────────────────────────┐     │
│ │ Search place or lat,lon    🔍│     │  ① 搜尋列
│ └──────────────────────────────┘     │
│                                 (◎)  │  ② 定位到手機 GPS
│                                 (▦)  │  ③ 地圖類型：Map / Satellite / Hybrid
│                                 (⚙)  │  ⑩ 工具：速度、Profile、匯出、匯入…
│              地  圖                  │  ④ 地圖：點一下依模式加點／選中心／加地標
│        ● 1 ── ● 2 ── ● 3             │     藍色＝正在編輯，紅色＝正在走
│                   ▲ (走路中的箭頭)    │
│      ★ 地標名稱                       │
│                                      │
│ ┌──────────────────────────────────┐ │
│ │ Route: 3 waypoints   [Start]  ▾  │ │  ⑤ 標題列：狀態、Start/Stop、收合
│ │ [ Circle | Route | Landmark ]    │ │  ⑥ 模式切換
│ │ [Once|Back & forth|Loop|Random]  │ │  ⑦ 模式專屬控制項（這裡是 Route）
│ │ Undo  Clear  [Save] [Routes]     │ │
│ │ [Shapes] Move  Cut  Paste Rotate │ │
│ │ Speed 15.0 km/h · drift ›        │ │  ⑧ 速度（點一下調整）
│ │ Length 320 m, one pass 1 min 17 s│ │  ⑨ 狀態說明
│ └──────────────────────────────────┘ │
└──────────────────────────────────────┘
```

| # | 元件 | 說明 |
|---|------|------|
| ① | 搜尋列 | 輸入地名（OpenStreetMap Nominatim 查詢）或座標 `25.0330,121.5654`。找到後地圖移過去，並依模式動作，見[搜尋](#搜尋)。 |
| ② | 定位按鈕 | 把地圖移到手機目前的 GPS 位置，並放一個藍點。 |
| ③ | 地圖類型 | 切換 Map（OpenStreetMap）、Satellite（Esri 衛星）、Hybrid（衛星＋道路與地名），會記住選擇。 |
| ④ | 地圖 | 兩指縮放、拖曳移動。點一下的效果依模式而定。編輯中的圖形是藍色，正在走的是紅色，紅色箭頭是目前位置和前進方向。 |
| ⑤ | 標題列 | 左邊顯示中心座標、waypoint 數或地標數；**Start / Stop** 開始或停止模擬；**▾ / ▴** 收合或展開面板（收合時 Start/Stop 仍可按，地圖更大）。 |
| ⑥ | 模式 | **Circle** 繞圈、**Route** 路線、**Landmark** 地標。 |
| ⑦ | 模式控制項 | 隨模式切換，見下面各節。 |
| ⑧ | 速度 | 顯示步行速度；開隨機速度時加 `±5`，走路中顯示目前實際速度，開 GPS 飄移時加 `drift`。點一下打開[速度對話框](#速度隨機速度與-gps-飄移)。 |
| ⑨ | 狀態 | 目前在走什麼，以及編輯中圖形的長度或面積、走一圈要多久、下一步該做什麼。 |
| ⑩ | 工具 | 選單：**Speed…**、**Profiles…**、**Export routes & landmarks…**、**Import routes & landmarks…**、**GPS update interval…**，見 [Profile、匯出與匯入](#profile匯出與匯入)。 |

### 地圖上的標記
| 標記 | 意思 |
|------|------|
| 綠色圓點 `1` | 路線起點 |
| 橘色圓點 `2`、`3`… | 其餘 waypoint，數字是順序 |
| 藍色線／藍色圓 | 正在畫、還沒存的路線／圓 |
| 橘色線／橘色圓 | 選取中的已存路線／地點：修改會存回，Start 走這一條 |
| 青綠色線／圓 | 其他已存的路線和地點，點一下選取 |
| 紅色線／紅色圓 | 正在走的路線／圓 |
| 紅底白箭頭 | 目前模擬位置，箭頭指向前進方向 |
| 藍點 | 按定位按鈕取得的手機 GPS 位置 |
| 紫色 ★＋名稱 | 一般地標 |
| 彩色符號＋名稱（較大） | favorite 地標，符號和顏色依類別 |

---

## Circle 模式：繞圈走
以一個中心點為圓心，沿著圓周一直走。

1. 點 **Circle**。
2. 在地圖上點一下（或搜尋地點、輸入座標，或點地標選 **Set as center**）設定圓心，會出現藍色的圓。
3. 用 **Radius** 滑桿調半徑，1 m 到 1 km。狀態列會顯示圓周長和走一圈要多久。
4. 按 **Start**，圓變紅色，開始繞圈。
5. 走路中可以調半徑和速度，即時生效（前提是編輯中的圓就是正在走的那個）。
6. 按 **Stop** 停止。

**儲存地點**
- **Save place**：把圓心和半徑存起來。預設名稱是 `Place N`，N 會接續目前最大的編號。
- **Saved places**：列出存好的地點。點名稱選取（切到 Circle、移到該點並套用半徑），點刪除鈕刪除。所有已存的地點也會畫在地圖上，見[地圖上的已存路線和地點](#地圖上的已存路線和地點)。
- 名稱和現有的相同會直接覆蓋。

---

## Route 模式：沿路線走
在地圖上依序點出 waypoint，連成一條路線來走。

### 畫路線
<img src="docs/screenshots/route-waypoints.png" width="270" alt="有編號 waypoint 的路線">

1. 點 **Route**。
2. 在地圖上依序點出 waypoint。每個點會顯示順序編號，第 1 點是綠色起點。也可以點地標選 **Add waypoint**。
3. **Undo** 移除最後一點，**Clear** 全部清掉。
4. 狀態列顯示總長度和走一趟要多久。

### 走完之後怎麼辦（End mode）
| 選項 | 行為 |
|------|------|
| **Once** | 走到終點就停在那裡，位置保持不動，直到按 Stop。 |
| **Back & forth** | 走到終點折返，來回不停。 |
| **Loop** | 走到終點接回起點，一圈一圈走。 |
| **Random** | 把 waypoint（至少 3 個）當成一塊區域的邊界，一筆畫掃過整個區域：每趟間隔 10 m，大多是沿最長邊來回的長直線，不交叉也不重複，走完回到起點再繞一輪。從第一個 waypoint 附近出發。狀態列顯示面積和一輪的長度與時間；走路中地圖上的紅線就是掃描路徑。區域至少要放得下一個 20 m 的方格；只靠比這更窄的地方相連的幾塊會分別掃過，中間用直線連接，這段會來回各走一次。 |

至少要 2 個 waypoint 才能 Start，Random 要 3 個。

### 地圖上的已存路線和地點
所有已存的 route 和 place 都會一直以青綠色畫在地圖上，每個模式都看得到。
- **點一下就選取**：會變成橘色，並自動切到 Route 或 Circle 模式。**按 Start 就走選取的這一條**。
- **修改會自動存回**。選取 route 時：
  - **移動點**：長按該點後拖曳。
  - **刪除點**：點一下該點，選 **Delete point**。
  - **新增點**：點地圖上離任一點 30 m 以內的地方。新點會插進最近的線段；點在起點或終點外側時，接在頭或尾。
  - Undo、end mode、Move、Rotate 也會存回。把點全部刪光時保留最後存的版本；要刪除整條 route 請到 Routes 清單。
- **點離選取的 route 超過 30 m 的地方**：取消選取。
- 選取 place 時，調 Radius 會存回；點地圖其他地方會設新的圓心並取消選取。
- Clear、Cut、Paste、Shapes 只會換掉編輯區的內容，不會動到已存的 route。
- 正在畫一條還沒存的新 route 時，點地圖一律是加點，即使點在已存的 route 上；先 Save（存完會自動選取）或 Clear，才能選別條。
- 還沒存的 route 的點也可以一樣拖曳和刪除。

### 儲存與載入
- **Save**：存成路線，連同 end mode 和筆畫斷點。預設名稱是 `Route N`（接續最大編號）；如果是用 Shapes 產生的，預設名稱是圖形名稱或 `Text 文字`。
- **Routes**：列出存好的路線（點數、長度、end mode）。點名稱選取並縮放到整條路線，點刪除鈕刪除。

### Shapes：自動產生圖形和文字
<img src="docs/screenshots/shapes-dialog.png" width="270" alt="Shapes & text 對話框">

按 **Shapes**，以**地圖目前的正中央**為中心產生路線，會取代目前的 waypoint：

| 圖形 | 參數 | 預設 end mode |
|------|------|---------------|
| Spiral 螺旋 | 半徑、旋轉角度 | Once |
| Triangle / Pentagon / Hexagon 三、五、六邊形 | 半徑、旋轉角度 | Loop |
| Text 文字 | 字高、旋轉角度、文字、字距 | Once |
| Circle tour 圓圈巡迴 | 在地圖上手動放的圓心（可設最內圈半徑、圈數、間隔；預設 15 m 和 35 m） | Loop |

- 半徑或字高可以是 5–5000 m。旋轉角度以度為單位、順時針，0 表示第一個頂點朝正北，文字則是由西往東讀。
- 文字支援 A–Z 和 0–9（小寫會轉成大寫），空白會空一格。每個字是一筆畫，字和字之間會直接「跳過去」，不會畫出連接線。
- 字距（Letter pitch）是一個字的起點到下一個字起點的距離，可以是 1–10000 m，留白就用預設值（字高的 0.75 倍）。小於字高一半時字會重疊。
- 對話框會記住上次的圖形和所有欄位。
- 曲線上的點（螺旋、Circle tour 的圓）間距約 5 m，不會更近。比 5 m 小很多的螺旋幾乎只剩起點和終點。

<img src="docs/screenshots/circle-tour.png" width="270" alt="繞五個圓心的 Circle tour">

**Circle tour** 繞著你手動放的圓心產生一個封閉、一筆畫的 loop：
1. Shapes › **Circle tour**，設定圓圈後按 Create。面板會換成 **Cancel / Clear / Create tour** 三個按鈕。
   - **Innermost circle radius 最內圈半徑**（1–1000 m，預設 15 m）
   - **Number of circles 圈數**，從最內圈往外擴展（1–10，預設 2）
   - **Spacing between circles 間隔**（1–1000 m，預設 20 m），所以預設是 15 m 和 35 m 兩圈
2. 點地圖放圓心，每個圓心會顯示它的各個圈。再點一次圓心就刪除；點在 landmark 上會把圓心放在
   landmark 的位置。**Clear** 清掉全部圓心。
3. 平移、縮放地圖，讓要用的圓心都**出現在畫面上**；畫面外的不會被算進去。
4. 按 **Create tour** 產生。按 **Cancel** 離開、不改動路線。

圓心是獨立的一種點，跟 landmark、waypoint 分開，而且會記住，下次還在。畫面內的每個圓心都會套用對話框設定的圓圈。各點依總長最短的順序走
（8 個點以內是真正的最佳順序，更多時是很接近最佳的順序）。從最內圈出發。在每個點：從面向上一個點的位置走上最內圈，
繞完整圈，再依序往外走到每個較大的圈並各繞完整圈，最外圈走到面向下一個點的位置後，
直線走向下一個點的最內圈。最後一個點走完後直線回到第一個點，然後重複。同一個位置的多個圓心只算一次。
產生後會取代目前的 waypoint。

### 移動、剪下貼上、旋轉
| 按鈕 | 用法 |
|------|------|
| **Move** | 按下後，下一次點地圖（或點地標、搜尋地點）會把整條路線的中心移到那裡。按鈕變成 **Cancel**，再按一次取消。 |
| **Cut** | 把整條路線剪到剪貼簿，編輯區清空。 |
| **Paste** | 按下後，下一次點地圖或搜尋會把剪貼簿的路線貼在那裡（以該點為中心），連同原本的 end mode 和名稱。剪貼簿會保留，可以貼很多次。 |
| **Rotate** | 以路線中心旋轉。拖滑桿或直接輸入角度（順時針，負數是逆時針，可以超過 ±180），有即時預覽；**OK** 確定，**Cancel** 還原。 |

移動和旋轉後，路線的大小和形狀（以公尺計）都不變。

---

## Landmark 模式：地標與 favorites
<img src="docs/screenshots/landmarks-map.png" width="270" alt="地圖上帶 favorite 圖示的地標">

地標是你標記的地點。不論在哪個模式，地標都會一直顯示在地圖上，可以拿來當圓心、waypoint 或移動和貼上的目標。

### 新增地標
1. 點 **Landmark**。
2. 點地圖（或搜尋地名，地名會成為預設名稱），輸入名稱。預設名稱是 `Landmark N`（接續最大編號）。
3. 新地標會放進**目前的 Active profile**（見 [Profile](#profile匯出與匯入)）。名稱和現有的相同會覆蓋位置，但保留原本的 favorite 類別和 profile，並加入 Active profile。

### 點地圖上的地標
會跳出選單，依模式提供：
- **Set as center**（Circle 模式）／**Add waypoint**（Route 模式）。走路中按 Set as center，會立刻把模擬位置移到該地標，繞著它走，不用先 Stop 再 Start。
- **Add to favorites** 或 **Change favorite category**
- **Remove from favorites**（已是 favorite 時）
- **Profiles…（…）**：這個地標屬於哪些 profile，可以勾選一到多個
- **Delete**

### Favorite 類別
<img src="docs/screenshots/favorite-category.png" width="270" alt="選擇 favorite 類別">

Favorite 地標會用類別的符號和顏色畫得比較大：

| 符號 | 類別 | | 符號 | 類別 |
|---|---|---|---|---|
| ★ | Star 星星 | | ♣ | Club 梅花 |
| 🌸 | Flower 花 | | ♦ | Diamond 方塊 |
| 🍄 | Mushroom 香菇 | | ♠ | Spade 黑桃 |
| ♥ | Heart 愛心 | | 🍀 | Clover 幸運草 |
| 💎 | Gem 寶石 | | 🚩 | Flag 旗子 |

舊版加入的 favorites 會自動變成 ★ Star。

### Landmarks 清單
按 **Landmarks** 打開清單：
- 上方篩選：**All**、**Favorites**，以及目前有用到的每個類別符號。
- 排序：favorites 在前並依類別分組，一般地標在後。
- 點名稱：關閉清單並把地圖移到該地標。
- 點右邊符號（沒有類別時是 ☆）：選類別或移除 favorite。
- 勾選多個後按 **Delete selected (N)**，確認後一次刪除。

---

## 速度、隨機速度與 GPS 飄移
點面板上的速度那一行，或工具（⚙）› **Speed…**，打開速度對話框。修改立刻生效，走路中也一樣。
- **速度**：1–30 km/h，預設 15 km/h。
- **Random ±5**（預設關）：速度在設定值上下 5 km/h 內飄動（不會低於 1 km/h）。每 4–12 秒換一個目標速度，並慢慢加速或減速過去。走路中面板的速度行會顯示目前實際速度 `(now 13.2)`。
- **Drift ±2 m**（預設開，只作用於路線）：模擬真實 GPS 的誤差，位置會往前進方向的左右兩側偏移最多 2 m。偏移量維持 4–6 秒後跳到新的值，位置仍依設定的間隔更新。
- **方向**：回報的方向跟著前進方向。路線上會往前看幾公尺，轉角時方向會平順地轉過去；繞圈時是切線方向。地圖上的紅色箭頭指向同一個方向。

### GPS 更新間隔
工具（⚙）› **GPS update interval…** 可以設定多久送出一次模擬位置：500、1000（預設）、1500、2000、3000 或 5000 ms。
走路中修改會立刻生效。速度不受影響：每次更新都依實際經過的時間移動，間隔越長只是每一步跨得越大。

以上設定（速度、半徑、兩個開關、更新間隔、地圖類型、Shapes 對話框）都會記住，下次開啟沿用。

---

## 搜尋、定位與地圖類型
### 搜尋
在搜尋列輸入後按鍵盤的搜尋鍵或 🔍：
- **座標**：`25.0330,121.5654` 或 `25.0330 121.5654`，直接使用，不用連網。
- **地名或地址**：透過 OpenStreetMap Nominatim 查詢，取第一筆結果。

找到後地圖會移過去，並且：
- Circle 模式：設為圓心
- Landmark 模式：新增地標，預設名稱是搜尋的字
- Route 模式：如果正在等待 Move 或 Paste，就把路線放在那裡

### 定位按鈕
把地圖移到手機目前的 GPS 位置（需要位置權限）並放一個藍點。拿不到即時定位時，會改用最後已知位置。
**注意**：模擬進行中，手機的 GPS 就是模擬出來的位置，所以這時候定位到的是模擬位置。

### 地圖類型
| 類型 | 來源 |
|------|------|
| Map | OpenStreetMap |
| Satellite | Esri World Imagery 衛星影像 |
| Hybrid | 衛星影像，再疊上 Esri 的道路和地名 |

圖磚會快取在 app 的快取目錄。

---

## 走路中繼續編輯
正在走的路線或圓會畫成紅色，跟編輯區分開：
- 路線按下 Start 後就交給模擬服務，編輯區會清空，可以接著畫下一條、存檔、載入其他路線或地點、加地標。
- 走路中只有**速度**和兩個開關會影響正在走的路。**半徑**只有在編輯中的圓就是正在走的那個時才會跟著變。
- 要改走另一條路線或另一個圓，先按 Stop，再選好之後按 Start。
- 按 Stop 後紅色路線就消失。想再走一次的話，請先存起來。

---

## 通知列與背景執行
- 模擬時會有一個常駐通知，顯示速度、路線長度或半徑，並有 **Stop** 按鈕，可以在其他 app 裡直接停止。點通知回到 Mock Walker。
- 模擬服務是前景服務，並持有 wake lock，關螢幕或切到其他 app 都會繼續走。
- 同時模擬 GPS、network、Android 12+ 的 fused provider，以及 Google Play 服務的 fused location，讓大多數 app 看到同一個位置。停止後會移除這些模擬來源，位置回到真實 GPS。

---

## Profile、匯出與匯入
<img src="docs/screenshots/profiles-dialog.png" width="270" alt="Profiles 對話框">

路線和地標分在不同的 **profile** 裡，也就是有名字的集合，例如「Default」、「台北」、「公司」。
- 每條路線屬於一個 profile；地標可以屬於一到多個（地標選單 › **Profiles…**）。
- **Default** 一定存在，不能刪除。加入 profile 功能前存的資料都在 Default 裡。
- 已存的地點（圓）和 Circle tour 的圓心不分 profile，一直都會顯示。

**工具 › Profiles…** 列出所有 profile，以及各有幾條路線、幾個地標：
- **勾選**：顯示這個 profile 的路線和地標（地圖上、Routes 和 Landmarks 清單裡）；取消勾選就隱藏。同時顯示多個 profile 時，Routes 清單會標出每條路線屬於哪個 profile。
- **Active**：新增的路線和地標會放進這個 profile。Active profile 一定是顯示的。
- **Delete**：刪除整個 profile（Default 除外）。它的路線全部刪除；地標如果也屬於其他 profile 就留在那裡，否則一起刪除。
- **New profile**：新增一個空的 profile。

**工具 › Export routes & landmarks…** 匯出成一個 JSON 檔：勾選一到多個 profile（一開始勾的是目前顯示中的），按 Export，選擇存放位置。檔案包含勾選的 profile 的所有路線，以及屬於其中任一 profile 的地標。

**工具 › Import routes & landmarks…** 開啟這樣的檔案，並問要放到哪裡：
- **Into a new profile**：建成一個新的 profile（預設用檔名，可以改），跟你原本的一起顯示；或
- **Into an existing profile**：加進一個既有的 profile。

匯入絕不會覆蓋任何東西。同一個 profile 裡已經有同名的路線，或其他地方已經有同名的地標，會自動改名，例如 `Route 1 (2)`。同名而且在同一個位置（1 m 以內）的地標視為同一個地點，只會把它加進這個 profile。檔案裡壞掉的項目會跳過並計數；不是 Mock Walker 匯出的檔案會被拒絕，並說明原因。

檔案格式是一般的 JSON，範例和欄位說明見[英文版 README](README.md#profiles-export-and-import)。

---

## 資料儲存
- 地點、路線、地標和 profile 都以 JSON 存在 app 的 SharedPreferences，只在手機上，不會上傳；除非你自己匯出檔案並分享出去。
- 解除安裝或清除 app 資料就會全部刪除。
- 網路只用在地圖圖磚和地名搜尋。

---

## 常見問題
**按 Start 跳出「Mock location unavailable」**
還沒把 Mock Walker 設成模擬位置 app，見[第一次使用前的設定](#第一次使用前的設定)第 2 步。

**其他 app 的位置沒變**
確認通知列有 Mock Walker 的通知（表示正在模擬），並把那個 app 關掉重開。少數 app 會偵測模擬位置。

**搜尋不到地點**
地名搜尋需要網路。可以改輸入座標 `緯度,經度`。

**Text 圖形沒有產生**
文字只支援 A–Z 和 0–9。

**定位按鈕跑到奇怪的地方**
模擬進行中，定位到的是模擬位置。先按 Stop 再定位。

---

## 開發：建置與檢查
- 用 Android Studio（Koala 以上）開啟這個資料夾，讓 Gradle sync，再執行到手機或模擬器。
- 指令列：`./gradlew assembleDebug`，APK 在 `app/build/outputs/apk/debug/app-debug.apk`。

**檢查**：`./check.sh` 跑的內容跟 CI 在每個 PR 上跑的一樣，包括 debug build、unit tests、ktlint 和 Android lint。
lint 或 Kotlin 有警告就會失敗；`./gradlew ktlintFormat` 可以自動修大部分格式問題。

**測試**（`app/src/test`，JVM 上執行）
- 幾何、旋轉、路線、圖形的 property tests（固定 seed）
- `RouteDraft` 路線編輯的狀態與不變條件
- `Store` / `Prefs` 的讀寫和舊資料相容
- `PanelLayoutTest`（Robolectric）：實際量測 Route 模式的面板加搜尋列不超過螢幕高度一半

**程式結構**（`app/src/main/java/com/example/mockwalker`）
| 檔案 | 內容 |
|------|------|
| `MainActivity` | 畫面、地圖繪製、控制項、啟動與停止 |
| `MockLocationService` | 前景服務，依設定的間隔推進並送出模擬位置 |
| `RouteDraft` | 編輯中的路線、斷點、剪貼簿、等待中的移動或貼上 |
| `RoutePath` / `AreaCoverage` / `Motion` | 沿路線取樣、掃過整個區域的路徑、隨機速度與 GPS 飄移 |
| `ShapeGen` / `ShapesDialog` | 螺旋、多邊形、文字路線與其對話框 |
| `PathTransform` / `GeoMath` | 移動、旋轉、大圓距離與方位 |
| `LandmarksDialog` / `FavCategory` | 地標清單、favorite 類別 |
| `MapLayers` / `MarkerIcons` / `Geocoder` | 底圖與衛星圖層、地圖標記繪製、搜尋 |
| `Store` / `Prefs` / `Naming` | 資料與設定儲存、自動編號 |
| `ProfileOps` / `Transfer` | Profile 的顯示、刪除與合併；匯出檔格式 |

---

## 運作原理
`MockLocationService` 是前景服務，每次更新（預設每秒，見 [GPS 更新間隔](#gps-更新間隔)）依「速度 × 經過時間」推進：
- 繞圈時角度增加 速度 ÷ 半徑 × dt。
- 走路線時沿折線前進對應的距離。
- Random 模式由 `AreaCoverage` 把邊界轉成 spanning-tree coverage 的一筆畫 loop（每趟 10 m），再當成 loop 路線來走。

接著呼叫 `LocationManager.setTestProviderLocation` 送出各個 provider 的位置，以及 Google Play 服務的 `setMockLocation`。
