<?php
/*
 一键创建多版本配置表
 访问: http://ry.400239.com/install_version.php
 执行完后删除本文件
*/
@require_once __DIR__ . '/include/db.config.php';

$host = defined('DB_HOST') ? DB_HOST : 'localhost';
$user = defined('DB_USER') ? DB_USER : 'ruyi';
$pass = defined('DB_PASSWD') ? DB_PASSWD : '';
$dbname = defined('DB_NAME') ? DB_NAME : 'ruyi';
$pre = defined('DB_PRE') ? DB_PRE : 'yyys_';
$table = $pre . 'app_version';

echo "<h2>📦 版本通道管理 - 数据库安装</h2>";
echo "<p>数据库: $dbname @ $host | 表前缀: $pre</p>";

try {
    $pdo = new PDO("mysql:host=$host;dbname=$dbname;charset=utf8", $user, $pass);
    $pdo->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);
    echo "<p style='color:green'>✅ 数据库连接成功</p>";
} catch (Exception $e) {
    die("<p style='color:red'>❌ 连接失败: " . htmlspecialchars($e->getMessage()) . "</p>");
}

$sql = "CREATE TABLE IF NOT EXISTS `$table` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `appid` int(10) NOT NULL DEFAULT '10000' COMMENT '应用ID',
  `name` varchar(50) NOT NULL DEFAULT '' COMMENT '版本通道名称',
  `tag` varchar(30) NOT NULL DEFAULT '' COMMENT '标识',
  `min_sdk` int(10) DEFAULT '0' COMMENT '最低SDK 0不限',
  `max_sdk` int(10) DEFAULT '0' COMMENT '最高SDK 0不限',
  `min_screen` int(10) DEFAULT '0' COMMENT '最小屏幕 0不限',
  `max_screen` int(10) DEFAULT '0' COMMENT '最大屏幕 0不限',
  `is_tv` enum('0','1') DEFAULT '0' COMMENT '仅TV',
  `is_phone` enum('0','1') DEFAULT '0' COMMENT '仅手机',
  `state` enum('y','n') DEFAULT 'y' COMMENT '状态',
  `version` varchar(20) DEFAULT '1.0' COMMENT '版本号',
  `url` varchar(500) DEFAULT '' COMMENT '下载地址',
  `update_notes` text COMMENT '更新说明',
  `downloadtype` enum('0','1','2') DEFAULT '0' COMMENT '下载类型',
  `downloadpwd` varchar(20) DEFAULT '' COMMENT '密码',
  `compel` enum('0','1') DEFAULT '0' COMMENT '强制更新',
  `sort` int(10) DEFAULT '0' COMMENT '排序',
  `createtime` int(10) DEFAULT '0' COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_appid` (`appid`),
  KEY `idx_tag` (`tag`)
) ENGINE=MyISAM DEFAULT CHARSET=utf8 COMMENT='应用多版本配置'";

try {
    $pdo->exec($sql);
    echo "<p style='color:green'>✅ 表 $table 创建成功 (或已存在)</p>";
} catch (Exception $e) {
    echo "<p style='color:red'>❌ 建表失败: " . htmlspecialchars($e->getMessage()) . "</p>";
}

$check = $pdo->query("SELECT COUNT(*) FROM `$table` WHERE appid=10000")->fetchColumn();
if ($check == 0) {
    $now = time();
    $stmt = $pdo->prepare("INSERT INTO `$table` 
        (appid,name,tag,min_sdk,max_sdk,state,version,url,update_notes,sort,createtime) 
        VALUES (10000,?,?,?,?,?,?,?,?,?,?)");
    
    $stmt->execute([10000,'安卓4.4更新专版','android44',19,20,'y','2.02','','Android 4.4-5.0 兼容专版
- 修复低版本设备黑屏
- 优化软件解码',2,$now]);
    
    $stmt->execute([10000,'手机专版','phone',0,0,'n','1.00','','手机屏幕优化版',3,$now]);
    $stmt->execute([10000,'平板专版','tablet',0,0,'n','1.00','','平板屏幕HD版',4,$now]);
    echo "<p style='color:green'>✅ 默认3个版本通道已插入</p>";
} else {
    echo "<p>ℹ️ 已有 $check 条版本通道数据，跳过默认插入</p>";
}

echo "<hr>";
echo "<h3>📋 当前版本通道列表</h3>";
$list = $pdo->query("SELECT * FROM `$table` WHERE appid=10000 ORDER BY sort ASC, id ASC")->fetchAll(PDO::FETCH_ASSOC);
echo "<table border='1' cellpadding='6' style='border-collapse:collapse;font-size:14px;'>";
echo "<tr style='background:#eee'><th>ID</th><th>名称</th><th>tag</th><th>SDK范围</th><th>TV/手机</th><th>版本号</th><th>状态</th><th>排序</th></tr>";
foreach ($list as $row) {
    $sdkRange = ($row['min_sdk']==0?'不限':$row['min_sdk']) . ' ~ ' . ($row['max_sdk']==0?'不限':$row['max_sdk']);
    $device = '';
    if ($row['is_tv']=='1') $device .= '📺TV ';
    if ($row['is_phone']=='1') $device .= '📱手机 ';
    if (!$device) $device = '不限';
    echo "<tr>";
    echo "<td>{$row['id']}</td>";
    echo "<td><strong>{$row['name']}</strong></td>";
    echo "<td><code>{$row['tag']}</code></td>";
    echo "<td>$sdkRange</td>";
    echo "<td>$device</td>";
    echo "<td>{$row['version']}</td>";
    echo "<td style='color:" . ($row['state']=='y'?'green':'gray') . "'>" . ($row['state']=='y'?'🟢开启':'⚪关闭') . "</td>";
    echo "<td>{$row['sort']}</td>";
    echo "</tr>";
}
echo "</table>";

echo "<hr>";
echo "<p style='color:orange'><strong>⚠️ 安装完成！请删除本文件 install_version.php</strong></p>";
echo "<p>API 测试: <a href='/api.php?app=10000&act=ini&data=test&sign=test&sdk=21&tv=1'>TV设备(SDK21)测试</a> | ";
echo "<a href='/api.php?app=10000&act=ini&data=test&sign=test&sdk=20&tv=1'>安卓4.4设备(SDK20)测试</a></p>";
?>