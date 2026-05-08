# 测试 NM1 系列配置导入接口
# 重启后端后执行：pwsh test-nm1-import.ps1

$json = @'
{
  "attribute_list": [
    {"relName":1,"connectChar":"-","propName":"壳架等级额定电流","output_name":"壳架电流","std_name":"壳架电流","options":[{"optCode":"63","optName":"63A","stValue":"63A","optValue":"63"},{"optCode":"125","optName":"125A","stValue":"125A","optValue":"125"},{"optCode":"250","optName":"250A","stValue":"250A","optValue":"250"}]},
    {"relName":1,"connectChar":"","propName":"额定极限短路分断能力(415V)","output_name":"额定极限短路分断能力≌额定电压等级","std_name":"额定极限短路分断能力","options":[{"optCode":"S","optName":"S 25kA","stValue":"25kA≌AC220/380V（220~242/280~415V）","optValue":"S25"},{"optCode":"S","optName":"S 35kA","stValue":"35kA≌AC220/380V（220~242/280~415V）","optValue":"S35"}]},
    {"relName":1,"connectChar":"","propName":"操作方式","output_name":"操作方式","std_name":"操作方式","options":[{"optCode":"","optName":"本体操作","stValue":"柜内本体正面操作","optValue":"本体操作"},{"optCode":"Z","optName":"Z【转动手柄操作】","stValue":"柜内旋转手柄操作","optValue":"Z【转动手柄操作】"},{"optCode":"P","optName":"P【电动操作】","stValue":"电动操作","optValue":"P【电动操作】"}]},
    {"relName":1,"connectChar":"/","propName":"极数","output_name":"极数","std_name":"极数","options":[{"optCode":"2","optName":"2P","stValue":"2P","optValue":"2P"},{"optCode":"3","optName":"3P","stValue":"3P","optValue":"3P"},{"optCode":"4","optName":"4P","stValue":"4P","optValue":"4P"}]},
    {"relName":1,"connectChar":"","propName":"脱扣器方式","output_name":"脱扣器类型","std_name":"脱扣器类型","options":[{"optCode":"3","optName":"3【复式脱扣器】","stValue":"热磁脱扣器","optValue":"3【复式脱扣器】"},{"optCode":"2","optName":"2【电磁式脱扣器】","stValue":"电磁脱扣器","optValue":"2【电磁式脱扣器】"}]},
    {"relName":1,"connectChar":"","propName":"附件代号","output_name":"","std_name":"附件代号","options":[{"optCode":"00","optName":"00【无附件】","stValue":"","optValue":"00【无附件】"},{"optCode":"08","optName":"08【报警触头】","stValue":"","optValue":"08【报警触头】"},{"optCode":"10","optName":"10【分励脱扣器】","stValue":"","optValue":"10【分励脱扣器】"},{"optCode":"18","optName":"18【分励+报警】","stValue":"","optValue":"18【分励+报警】"},{"optCode":"20","optName":"20【辅助触头】","stValue":"","optValue":"20【辅助触头】"},{"optCode":"28","optName":"28【辅助+报警】","stValue":"","optValue":"28【辅助+报警】"},{"optCode":"30","optName":"30【欠压脱扣器】","stValue":"","optValue":"30【欠压脱扣器】"},{"optCode":"38","optName":"38【欠压+报警】","stValue":"","optValue":"38【欠压+报警】"},{"optCode":"40","optName":"40【分励辅助】","stValue":"","optValue":"40【分励辅助】"},{"optCode":"48","optName":"48【分励辅助+报警】","stValue":"","optValue":"48【分励辅助+报警】"},{"optCode":"50","optName":"50【分励欠压】","stValue":"","optValue":"50【分励欠压】"},{"optCode":"60","optName":"60【双辅助】","stValue":"","optValue":"60【双辅助】"},{"optCode":"68","optName":"68【双辅助+报警】","stValue":"","optValue":"68【双辅助+报警】"},{"optCode":"70","optName":"70【辅助欠压】","stValue":"","optValue":"70【辅助欠压】"},{"optCode":"78","optName":"78【辅助欠压+报警】","stValue":"","optValue":"78【辅助欠压+报警】"}]},
    {"relName":1,"connectChar":"","propName":"保护用途","output_name":"","std_name":"保护用途","options":[{"optCode":"","optName":"配电保护","stValue":"","optValue":"配电"},{"optCode":"2","optName":"2【电动机保护】","stValue":"","optValue":"2【电动机保护】"}]},
    {"relName":1,"connectChar":"","propName":"N极型式","output_name":"","std_name":"N极型式","options":[{"optCode":"A","optName":"A","stValue":"","optValue":"A"},{"optCode":"B","optName":"B","stValue":"","optValue":"B"},{"optCode":"","optName":"null","stValue":"","optValue":"null"}]},
    {"relName":1,"connectChar":" ","propName":"额定电流","output_name":"额定脱扣电流","std_name":"额定脱扣电流","options":[{"optCode":"10A","optName":"10A","stValue":"10A","optValue":"10"},{"optCode":"16A","optName":"16A","stValue":"16A","optValue":"16"},{"optCode":"20A","optName":"20A","stValue":"20A","optValue":"20"},{"optCode":"25A","optName":"25A","stValue":"25A","optValue":"25"},{"optCode":"32A","optName":"32A","stValue":"32A","optValue":"32"},{"optCode":"40A","optName":"40A","stValue":"40A","optValue":"40"},{"optCode":"50A","optName":"50A","stValue":"50A","optValue":"50"},{"optCode":"63A","optName":"63A","stValue":"63A","optValue":"63"},{"optCode":"80A","optName":"80A","stValue":"80A","optValue":"80"},{"optCode":"100A","optName":"100A","stValue":"100A","optValue":"100"},{"optCode":"125A","optName":"125A","stValue":"125A","optValue":"125"},{"optCode":"160A","optName":"160A","stValue":"160A","optValue":"160"},{"optCode":"180A","optName":"180A","stValue":"180A","optValue":"180"},{"optCode":"200A","optName":"200A","stValue":"200A","optValue":"200"},{"optCode":"225A","optName":"225A","stValue":"225A","optValue":"225"},{"optCode":"250A","optName":"250A","stValue":"250A","optValue":"250"}]},
    {"relName":1,"connectChar":" ","propName":"壳体类型","output_name":"","std_name":"壳体类型","options":[{"optCode":"","optName":"常规","stValue":"","optValue":"常规"},{"optCode":"透明","optName":"透明","stValue":"","optValue":"透明"}]},
    {"relName":1,"connectChar":" 分励电压:","propName":"分励工作电压","output_name":"","std_name":"分励工作电压","options":[{"optCode":"AC230V","optName":"AC230V","stValue":"","optValue":"AC230V"},{"optCode":"AC400V","optName":"AC400V","stValue":"","optValue":"AC400V"},{"optCode":"DC24V","optName":"DC24V","stValue":"","optValue":"DC24V"},{"optCode":"","optName":"null","stValue":"","optValue":"null"}]},
    {"relName":1,"connectChar":" 欠压电压:","propName":"欠压工作电压","output_name":"","std_name":"欠压工作电压","options":[{"optCode":"AC230V","optName":"AC230V","stValue":"","optValue":"AC230V"},{"optCode":"AC400V","optName":"AC400V","stValue":"","optValue":"AC400V"},{"optCode":"","optName":"null","stValue":"","optValue":"null"}]},
    {"relName":1,"connectChar":" 分励欠压电压:","propName":"分励欠压电压","output_name":"","std_name":"分励欠压电压","options":[{"optCode":"","optName":"null","stValue":"","optValue":"null"},{"optCode":"AC230V","optName":"AC230V","stValue":"","optValue":"AC230V"},{"optCode":"AC400V","optName":"AC400V","stValue":"","optValue":"AC400V"}]},
    {"relName":1,"connectChar":" 电操电压:","propName":"电操电压","output_name":"","std_name":"电操电压","options":[{"optCode":"","optName":"null","stValue":"","optValue":"null"},{"optCode":"AC230V","optName":"AC230V","stValue":"","optValue":"AC230V"},{"optCode":"AC400V","optName":"AC400V","stValue":"","optValue":"AC400V"}]},
    {"relName":1,"connectChar":" ","propName":"接线形式","output_name":"塑壳断路器安装接线方式","std_name":"塑壳断路器安装接线方式","options":[{"optCode":"","optName":"板前接线","stValue":"固定式安装板前接线","optValue":"板前"},{"optCode":"板后接线","optName":"板后接线","stValue":"固定式安装板后水平接线≌固定式安装板后垂直接线","optValue":"板后接线"},{"optCode":"插入式","optName":"插入式接线","stValue":"插入式安装板后水平接线≌插入式安装板前接线≌插入式安装板后垂直接线","optValue":"插入式"}]},
    {"relName":1,"connectChar":" ","propName":"派生代号","output_name":"","std_name":"派生代号","options":[{"optCode":"G","optName":"G【升级型】","stValue":"","optValue":"G【升级型】"}]},
    {"relName":0,"connectChar":"","propName":"备注","output_name":"","std_name":"备注","options":[]}
  ],
  "rel":{"key":"壳架等级额定电流","value":"额定极限短路分断能力(415V)","options":{"63A":{"S":"25kA"},"125A":{"S":"35kA"},"250A":{"S":"35kA"}}},
  "customInfo":{"额定电压等级":"AC220/380V（220~242/280~415V）"},
  "s_id":1,"p_id":1,"s_name":"交流塑壳断路器","stName":"塑壳式断路器","series_prefix":"NM1","production":"NM1系列塑料外壳式断路器(升级型)"
}
'@

Write-Host "=== 调用导入接口 ===" -ForegroundColor Cyan
$response = Invoke-RestMethod -Uri "http://localhost:8080/api/admin/configurator/import" `
    -Method POST `
    -Body $json `
    -ContentType "application/json; charset=utf-8"

Write-Host "code: $($response.code)"
Write-Host "templateCode: $($response.data.templateCode)"
Write-Host "slotLookupRows: $($response.data.slotLookupRows)"
Write-Host ""
Write-Host "=== 生成的正则 ===" -ForegroundColor Green
Write-Host $response.data.regex
