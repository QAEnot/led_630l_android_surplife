import Foundation
import CoreBluetooth
import AppKit

// Read-only inquiry for the device identified by the service data MAC passed on launch.
// A single FF01 command is permitted: C2 EA81 state query. Never write image or settings.
guard CommandLine.arguments.count == 3 else { exit(64) }
let target = CommandLine.arguments[1].lowercased().replacingOccurrences(of:":",with:"")
guard target.count == 12, target.allSatisfy({ $0.isHexDigit }) else {exit(64)}
let file = CommandLine.arguments[2]
guard !FileManager.default.fileExists(atPath:file), FileManager.default.createFile(atPath:file, contents:nil) else { exit(73) }
let out = try FileHandle(forWritingTo: URL(fileURLWithPath:file))
let iso = ISO8601DateFormatter()
iso.formatOptions = [.withInternetDateTime,.withFractionalSeconds]
func log(_ text:String) {
    out.write(Data("\(iso.string(from:Date()))  \(text)\n".utf8))
}
extension Data {
    var hex: String { map {String(format:"%02x",$0)}.joined() }
}
let svc = CBUUID(string:"FFFF"), tx = CBUUID(string:"FF01"), rx = CBUUID(string:"FF02")
final class Probe: NSObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    var manager:CBCentralManager!
    var device:CBPeripheral?
    var pending = Set<ObjectIdentifier>()
    var seen = Set<UUID>()
    var candidates = Set<UUID>()
    var finished = false
    var started = false
    var sent = false
    var replied = false
    var timeout:DispatchWorkItem?
    var fragment = Data()
    func arm(_ secs:Double, _ reason:String) {
        timeout?.cancel()
        let task = DispatchWorkItem { [weak self] in self?.finish(reason) }
        timeout=task
        DispatchQueue.main.asyncAfter(deadline:.now()+secs, execute:task)
    }
    func start() {
        log("macOS \(ProcessInfo.processInfo.operatingSystemVersionString), CoreBluetooth, target=\(target), authorization=\(CBManager.authorization.rawValue)")
        arm(90,"Таймаут доступа к Bluetooth")
        manager = CBCentralManager(delegate:self, queue:.main,options:[CBCentralManagerOptionShowPowerAlertKey:false])
    }
    func finish(_ message:String) {
        if finished {return}
        finished=true
        timeout?.cancel()
        if manager.isScanning {manager.stopScan()}
        log("\(message). Обнаружено BLE-устройств: \(seen.count), кандидатов: \(candidates.count)")
        if let d=device {
            manager.cancelPeripheralConnection(d)
            log("Запрошено завершение BLE-сеанса")
        }
        DispatchQueue.main.asyncAfter(deadline:.now()+0.7) { log("END"); exit(0) }
    }
    func centralManagerDidUpdateState(_ central:CBCentralManager) {
        log("Bluetooth state=\(central.state.rawValue) authorization=\(CBManager.authorization.rawValue)")
        switch central.state {
        case .poweredOn:
            guard !started else { return }
            started=true
            arm(25,"Целевое устройство не найдено за 25 секунд")
            log("SCAN")
            central.scanForPeripherals(withServices:nil, options:[CBCentralManagerScanOptionAllowDuplicatesKey:true])
        case .unauthorized: finish("macOS не разрешила доступ к Bluetooth")
        case .poweredOff: finish("Bluetooth выключен")
        case .unsupported: finish("BLE недоступен")
        default: break
        }
    }
    func centralManager(_ central:CBCentralManager,didDiscover p:CBPeripheral,advertisementData ad:[String:Any],rssi:NSNumber) {
        guard device==nil, !finished else {return}
        seen.insert(p.identifier)
        let name=(ad[CBAdvertisementDataLocalNameKey] as? String) ?? p.name ?? ""
        let sd=(ad[CBAdvertisementDataServiceDataKey] as? [CBUUID:Data]) ?? [:]
        let uuids=(ad[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID]) ?? []
        let md=ad[CBAdvertisementDataManufacturerDataKey] as? Data
        let vendor=sd.filter { $0.key.uuidString.uppercased().hasPrefix("5A") }
        let match=vendor.values.first { $0.count>=10 && Data($0.dropFirst(2).prefix(6)).hex==target }
        if name.uppercased().hasPrefix("IOTBT") || !vendor.isEmpty || uuids.contains(svc) || md?.hex.hasPrefix("005a")==true {
            if candidates.insert(p.identifier).inserted {
                let t=vendor.values.first.map{ $0.count>=10 ? Data($0.dropFirst(8).prefix(2)).hex : "?" } ?? "?"
                log("Кандидат name=\(name) product=\(t) MAC-match=\(match != nil) RSSI=\(rssi)")
            }
        }
        guard let data=match else {return}
        log("MATCH name=\(name) CoreBluetooth=\(p.identifier) RSSI=\(rssi) connectable=\(String(describing:ad[CBAdvertisementDataIsConnectable]))")
        for (k,v) in sd {log("Service data \(k.uuidString) \(v.hex)")}
        log("Manufacturer data \(md?.hex ?? "-") services=\(uuids.map{$0.uuidString})")
        guard data[8]==0 && data[9]==0xc2 else {finish("Найден MAC с другим ID");return}
        if data.count>=12 { log("Product=00C2 FW=\(data[10]) LED=\(data[11])") }
        central.stopScan()
        device=p
        p.delegate=self
        arm(14,"Таймаут подключения")
        log("CONNECT")
        central.connect(p,options:nil)
    }
    func centralManager(_ central:CBCentralManager,didConnect p:CBPeripheral) {
        guard !finished else {return}
        log("CONNECTED maxWriteWithResponse=\(p.maximumWriteValueLength(for:.withResponse)) maxWriteWithoutResponse=\(p.maximumWriteValueLength(for:.withoutResponse))")
        arm(14,"Таймаут discovery")
        p.discoverServices(nil)
    }
    func centralManager(_ central:CBCentralManager,didFailToConnect p:CBPeripheral,error:Error?) { finish("Ошибка подключения \(String(describing:error))") }
    func centralManager(_ central:CBCentralManager,didDisconnectPeripheral p:CBPeripheral,error:Error?) {
        log("DISCONNECTED \(String(describing:error))")
        if !finished {finish("Соединение прервано")}
    }
    func peripheral(_ p:CBPeripheral,didDiscoverServices error:Error?) {
        guard !finished else {return}
        guard error==nil, let services=p.services,!services.isEmpty else {finish("Нет сервисов \(String(describing:error))");return}
        for s in services {
            log("GATT service \(s.uuid.uuidString)")
            pending.insert(ObjectIdentifier(s))
            p.discoverCharacteristics(nil,for:s)
        }
    }
    func peripheral(_ p:CBPeripheral,didDiscoverCharacteristicsFor s:CBService,error:Error?) {
        guard !finished else { return }
        if let e=error {log("Discovery \(s.uuid): \(e)")}
        for c in s.characteristics ?? [] {
            log("GATT \(s.uuid.uuidString)/\(c.uuid.uuidString) properties=0x\(String(c.properties.rawValue,radix:16))")
        }
        pending.remove(ObjectIdentifier(s))
        guard pending.isEmpty else {return}
        guard let list=p.services?.first(where:{$0.uuid==svc})?.characteristics,
              let notify=list.first(where:{$0.uuid==rx}),list.contains(where:{$0.uuid==tx}),
              notify.properties.contains(.notify) || notify.properties.contains(.indicate) else {finish("Нет профиля FFFF/FF01/FF02");return}
        arm(7,"Таймаут подписки")
        p.setNotifyValue(true,for:notify)
    }
    func peripheral(_ p:CBPeripheral,didUpdateNotificationStateFor c:CBCharacteristic,error:Error?) {
        guard !finished,c.uuid==rx,!sent else {return}
        log("FF02 subscribed=\(c.isNotifying) error=\(String(describing:error))")
        guard error==nil,c.isNotifying,let w=c.service?.characteristics?.first(where:{$0.uuid==tx}) else {finish("Ошибка подписки");return}
        guard w.properties.contains(.write) || w.properties.contains(.writeWithoutResponse) else {finish("Нет записи FF01");return}
        let type:CBCharacteristicWriteType = w.properties.contains(.write) ? .withResponse : .withoutResponse
        let query=Data([0,1,128,0,0,4,5,10,0xea,0x81,0x8a,0x8b])
        sent=true
        log("TX FF01 \(query.hex) response=\(type == .withResponse)")
        arm(7,"Нет распознанного ответа EA81")
        p.writeValue(query,for:w,type:type)
    }
    func peripheral(_ p:CBPeripheral,didWriteValueFor c:CBCharacteristic,error:Error?) {
        log("GATT write \(c.uuid.uuidString) error=\(String(describing:error))")
        if error != nil {finish("Ошибка записи запроса")}
    }
    func peripheral(_ p:CBPeripheral,didUpdateValueFor c:CBCharacteristic,error:Error?) {
        guard !finished,c.uuid==rx,let b=c.value else {return}
        log("RX FF02 \(b.hex) error=\(String(describing:error))")
        var data=[UInt8](b)
        if data.count>=8 && data[2]==128 && data[3]==0 {
            fragment=b
        } else if !fragment.isEmpty {fragment.append(b)}
        if !fragment.isEmpty {
            let count=Int(fragment[6])+7
            guard fragment.count>=count else {return}
            data=Array(fragment.prefix(count).dropFirst(8))
            fragment=Data()
        }
        guard data.count>=10,data[0]==0xea,data[1]==0x81 else {return}
        log("EA81 body=\(Data(data).hex) product=\(Data(data[3...4]).hex) led=\(data[5]) power=\(String(data[6],radix:16)) mode=\(String(data[7],radix:16))")
        if data.count>=19 {log("bytes[17:19]=\(Data(data[17...18]).hex) countHint=\(Int(data[17])*256+Int(data[18]))")}
        if sent && !replied {
            replied=true
            arm(1.0,"Получен EA81")
        }
    }
}
let application=NSApplication.shared
let probe=Probe()
probe.start()
application.run()
