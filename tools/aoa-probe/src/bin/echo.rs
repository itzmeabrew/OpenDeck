use std::{error::Error, time::Duration};

fn main() -> Result<(), Box<dyn Error>> {
    let devices = rusb::devices()?;
    let device = devices.iter().find(|device| {
        device.device_descriptor().is_ok_and(|d| {
            d.vendor_id() == 0x18d1 && matches!(d.product_id(), 0x2d00 | 0x2d01)
        })
    }).ok_or("Accessory device 18d1:2d00 or 18d1:2d01 not found")?;
    let config = device.active_config_descriptor()?;
    let setting = config.interfaces().flat_map(|i| i.descriptors()).find(|setting| {
        setting.class_code() == 0xff && setting.sub_class_code() == 0xff
            && setting.protocol_code() == 0
            && setting.endpoint_descriptors().any(|e| e.transfer_type() == rusb::TransferType::Bulk && e.direction() == rusb::Direction::In)
            && setting.endpoint_descriptors().any(|e| e.transfer_type() == rusb::TransferType::Bulk && e.direction() == rusb::Direction::Out)
    }).ok_or("No accessory bulk endpoints found")?;
    let input = setting.endpoint_descriptors().find(|e| e.transfer_type() == rusb::TransferType::Bulk && e.direction() == rusb::Direction::In).unwrap().address();
    let output = setting.endpoint_descriptors().find(|e| e.transfer_type() == rusb::TransferType::Bulk && e.direction() == rusb::Direction::Out).unwrap().address();
    let handle = device.open().map_err(|e| format!("Accessory USB open failed: {e}. Check its Windows driver."))?;
    println!("Accessory interface {}, endpoints IN {input:#04x}, OUT {output:#04x}", setting.interface_number());
    handle.claim_interface(setting.interface_number()).map_err(|e| format!("Claim accessory interface failed: {e}"))?;
    let message = b"OpenDeck USB echo";
    let timeout = Duration::from_secs(10);
    let written = handle.write_bulk(output, message, timeout).map_err(|e| format!("USB write failed: {e}"))?;
    if written != message.len() {
        return Err("Incomplete USB write".into());
    }
    let mut received = [0; 64];
    let count = handle.read_bulk(input, &mut received, timeout).map_err(|e| format!("USB read failed: {e}"))?;
    if &received[..count] != message {
        return Err("Echo response did not match".into());
    }
    println!("USB echo succeeded: {}", String::from_utf8_lossy(&received[..count]));
    Ok(())
}
