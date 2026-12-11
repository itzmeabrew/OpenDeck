use std::{error::Error, time::Duration};

const SAMSUNG_VENDOR: u16 = 0x04e8;
const GALAXY_USB_PRODUCT: u16 = 0x6860;
const GET_PROTOCOL: u8 = 51;

fn probe() -> Result<u16, Box<dyn Error>> {
    let devices = rusb::devices()?;
    let mut matches = devices.iter().filter(|device| {
        device.device_descriptor().is_ok_and(|descriptor| {
            descriptor.vendor_id() == SAMSUNG_VENDOR
                && descriptor.product_id() == GALAXY_USB_PRODUCT
        })
    });
    let device = matches.next().ok_or("Samsung USB device 04e8:6860 not found")?;
    if matches.next().is_some() {
        return Err("More than one matching Samsung device. Connect only the test phone.".into());
    }
    let handle = device.open().map_err(|error| {
        format!("Windows USB open failed: {error}. AOA support is undetermined.")
    })?;
    let mut version = [0; 2];
    // AOA GET_PROTOCOL is a vendor request sent from device to host.
    let transferred = handle
        .read_control(0xc0, GET_PROTOCOL, 0, 0, &mut version, Duration::from_secs(2))
        .map_err(|error| format!("AOA GET_PROTOCOL failed: {error}"))?;
    if transferred != version.len() {
        return Err(format!("Expected 2 protocol bytes, received {transferred}").into());
    }
    match u16::from_le_bytes(version) {
        version @ (1 | 2) => Ok(version),
        version => Err(format!("Unrecognized AOA protocol version: {version}").into()),
    }
}

fn main() -> std::process::ExitCode {
    match probe() {
        Ok(version) => {
            println!("Phone answered AOA GET_PROTOCOL with version {version}");
            std::process::ExitCode::SUCCESS
        }
        Err(error) => {
            eprintln!("{error}");
            std::process::ExitCode::FAILURE
        }
    }
}
