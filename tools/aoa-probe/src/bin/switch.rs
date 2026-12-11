use std::{error::Error, time::Duration};

fn main() -> Result<(), Box<dyn Error>> {
    let devices = rusb::devices()?;
    let mut matches = devices.iter().filter(|device| {
        device.device_descriptor().is_ok_and(|descriptor| {
            descriptor.vendor_id() == 0x04e8 && descriptor.product_id() == 0x6860
        })
    });
    let device = matches.next().ok_or("Samsung 04e8:6860 not found")?;
    if matches.next().is_some() {
        return Err("More than one Samsung 04e8:6860 device found".into());
    }
    let handle = device.open().map_err(|error| format!("Windows USB open failed: {error}"))?;
    let timeout = Duration::from_secs(2);
    let mut protocol = [0; 2];
    if handle.read_control(0xc0, 51, 0, 0, &mut protocol, timeout)? != 2
        || u16::from_le_bytes(protocol) == 0
    {
        return Err("Invalid AOA protocol response".into());
    }
    for (index, value) in ["OpenDeck", "OpenDeck Echo", "USB echo test", "1.0"]
        .iter()
        .enumerate()
    {
        let data = format!("{value}\0");
        if handle.write_control(0x40, 52, 0, index as u16, data.as_bytes(), timeout)?
            != data.len()
        {
            return Err("Incomplete AOA identification string".into());
        }
    }
    handle.write_control(0x40, 53, 0, 0, &[], timeout)?;
    println!("Accessory mode requested. Check the phone for the OpenDeck Echo prompt.");
    Ok(())
}
