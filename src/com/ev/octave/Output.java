package com.ev.octave;

import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;

import java.util.List;

/** Where the music comes out. Needs no permission. */
final class Output {
    private Output() {}

    /** The headphones, earbuds, speaker or car the music goes to; null for the phone's own speaker. */
    static AudioDeviceInfo now(AudioManager audio, AudioAttributes music) {
        if (Build.VERSION.SDK_INT >= 33) {
            List<AudioDeviceInfo> to = audio.getAudioDevicesForAttributes(music);
            if (to != null && !to.isEmpty()) {
                for (AudioDeviceInfo d : to) if (kind(d) != null) return d;
                return null;
            }
        }
        AudioDeviceInfo found = null;
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) if (kind(d) != null && (found == null || bluetooth(d))) found = d;
        return found;
    }

    /** Android Auto takes the sound to the car this way, and so does casting the phone's screen. */
    static boolean car(AudioDeviceInfo d) { return d != null && "car".equals(kind(d)); }

    static boolean bluetooth(AudioDeviceInfo d) { return "bluetooth".equals(kind(d)); }

    /** What its sound is remembered under. Bluetooth ones have a name of their own; anything with a plug is alike to the phone. */
    static String key(AudioDeviceInfo d) { return d == null ? null : bluetooth(d) ? "bluetooth " + d.getProductName() : kind(d); }

    /** As the equalizer names it. */
    static String name(AudioDeviceInfo d) { return d == null ? "This phone" : car(d) ? "Android Auto" : bluetooth(d) ? d.getProductName().toString() : "wired".equals(kind(d)) ? "Wired headphones" : "USB headphones"; }

    private static String kind(AudioDeviceInfo d) {
        switch (d.getType()) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
            case AudioDeviceInfo.TYPE_HEARING_AID: return "bluetooth";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET: return "wired";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET: return "usb";
            case AudioDeviceInfo.TYPE_REMOTE_SUBMIX: return "car";
            default: return null;
        }
    }
}
