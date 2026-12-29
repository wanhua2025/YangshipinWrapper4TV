-- ============================================
-- 多版本配置表 yyys_app_version
-- 支持动态添加: 安卓4.4专版、手机专版、平板专版 等
-- ============================================
DROP TABLE IF EXISTS `yyys_app_version`;
CREATE TABLE `yyys_app_version` (
  `id` int(10) NOT NULL AUTO_INCREMENT,
  `appid` int(10) NOT NULL DEFAULT '10000' COMMENT '所属应用ID',
  `name` varchar(50) NOT NULL DEFAULT '' COMMENT '版本通道名称 如:安卓4.4专版',
  `tag` varchar(30) NOT NULL DEFAULT '' COMMENT '标识 如:android44 phone tablet',
  `min_sdk` int(10) DEFAULT '0' COMMENT '最低SDK版本 0不限',
  `max_sdk` int(10) DEFAULT '0' COMMENT '最高SDK版本 0不限',
  `min_screen` int(10) DEFAULT '0' COMMENT '最小屏幕尺寸(英寸) 0不限',
  `max_screen` int(10) DEFAULT '0' COMMENT '最大屏幕尺寸(英寸) 0不限',
  `is_tv` enum('0','1') DEFAULT '0' COMMENT '是否仅TV设备 0不限 1仅TV',
  `is_phone` enum('0','1') DEFAULT '0' COMMENT '是否仅手机 0不限 1仅手机',
  `state` enum('y','n') DEFAULT 'y' COMMENT '状态 y开启 n关闭',
  `version` varchar(20) DEFAULT '1.0' COMMENT '版本号',
  `url` varchar(500) DEFAULT '' COMMENT '下载地址',
  `update_notes` text COMMENT '更新说明',
  `downloadtype` enum('0','1','2') DEFAULT '0' COMMENT '下载类型 0直连 1蓝奏云 2乐家市场',
  `downloadpwd` varchar(20) DEFAULT '' COMMENT '网盘密码',
  `compel` enum('0','1') DEFAULT '0' COMMENT '是否强制更新',
  `sort` int(10) DEFAULT '0' COMMENT '排序 数字越小越优先',
  `createtime` int(10) DEFAULT '0' COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_appid` (`appid`),
  KEY `idx_tag` (`tag`)
) ENGINE=MyISAM DEFAULT CHARSET=utf8 COMMENT='应用多版本配置';

-- 默认插入安卓4.4专版示例 (SDK 19-20)
INSERT INTO `yyys_app_version` 
(`appid`,`name`,`tag`,`min_sdk`,`max_sdk`,`state`,`version`,`url`,`update_notes`,`sort`,`createtime`) 
VALUES 
(10000,'安卓4.4更新专版','android44',19,20,'y','2.02','','Android 4.4-5.0 兼容专版\n- 修复低版本设备黑屏问题\n- 优化软件解码兼容性',2,UNIX_TIMESTAMP()),
(10000,'手机专版','phone',0,0,'0','1.00','','手机屏幕优化版',3,UNIX_TIMESTAMP()),
(10000,'平板专版','tablet',0,0,'0','1.00','','平板屏幕HD版',4,UNIX_TIMESTAMP());