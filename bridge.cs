using System;
using System.Runtime.InteropServices;
using System.Diagnostics;
using System.Collections.Generic;
using System.Threading;

namespace YSPTVKeyboard {
    public class Program {
        [DllImport("user32.dll", CharSet = CharSet.Auto, SetLastError = true)]
        public static extern IntPtr SetWindowsHookEx(int idHook, LowLevelKeyboardProc lpfn, IntPtr hMod, uint dwThreadId);
        [DllImport("user32.dll", CharSet = CharSet.Auto, SetLastError = true)]
        public static extern bool UnhookWindowsHookEx(IntPtr hhk);
        [DllImport("user32.dll", CharSet = CharSet.Auto, SetLastError = true)]
        public static extern IntPtr CallNextHookEx(IntPtr hhk, int nCode, IntPtr wParam, IntPtr lParam);
        [DllImport("kernel32.dll", CharSet = CharSet.Auto, SetLastError = true)]
        public static extern IntPtr GetModuleHandle(string lpModuleName);

        public delegate IntPtr LowLevelKeyboardProc(int nCode, IntPtr wParam, IntPtr lParam);

        [StructLayout(LayoutKind.Sequential)]
        public struct KBDLLHOOKSTRUCT {
            public uint vkCode;
            public uint scanCode;
            public uint flags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        private const int WH_KEYBOARD_LL = 13;
        private const int WM_KEYDOWN = 0x0100;
        private static IntPtr _hookId;
        private static HashSet<uint> _seen = new HashSet<uint>();
        private static string _adb;
        private static string _dev;
        private static LowLevelKeyboardProc _proc;

        public static void Main(string[] args) {
            if (args.Length < 2) { Console.WriteLine("Usage: bridge.exe <adb_path> <device>"); return; }
            _adb = args[0]; _dev = args[1];

            _proc = HookCallback;
            using (Process curProcess = Process.GetCurrentProcess())
            using (ProcessModule curModule = curProcess.MainModule) {
                _hookId = SetWindowsHookEx(WH_KEYBOARD_LL, _proc, GetModuleHandle(curModule.ModuleName), 0);
            }
            Console.WriteLine("Bridge running. Press Ctrl+C to exit.");
            Thread.Sleep(Timeout.Infinite);
        }

        private static IntPtr HookCallback(int nCode, IntPtr wParam, IntPtr lParam) {
            if (nCode >= 0 && wParam == (IntPtr)WM_KEYDOWN) {
                KBDLLHOOKSTRUCT kbd = (KBDLLHOOKSTRUCT)Marshal.PtrToStructure(lParam, typeof(KBDLLHOOKSTRUCT));
                if (!_seen.Contains(kbd.vkCode)) {
                    _seen.Add(kbd.vkCode);
                    int ak = MapKey(kbd.vkCode);
                    if (ak >= 0) {
                        Console.WriteLine("VK={0:X2} -> Android={1}", kbd.vkCode, ak);
                        try {
                            ProcessStartInfo psi = new ProcessStartInfo(_adb);
                            psi.Arguments = string.Format("-s {0} shell input keyevent {1}", _dev, ak);
                            psi.UseShellExecute = false;
                            psi.CreateNoWindow = true;
                            Process.Start(psi).WaitForExit(50);
                        } catch {}
                    }
                }
            } else if (nCode >= 0) {
                _seen.Clear();
            }
            return CallNextHookEx(_hookId, nCode, wParam, lParam);
        }

        private static int MapKey(uint vk) {
            switch (vk) {
                case 0x26: return 19;
                case 0x28: return 20;
                case 0x25: return 21;
                case 0x27: return 22;
                case 0x0D: return 23;
                case 0x20: return 23;
                case 0x1B: return 4;
                case 0x08: return 4;
                case 0x57: return 19;
                case 0x53: return 20;
                case 0x41: return 21;
                case 0x44: return 22;
                case 0x21: return 19;
                case 0x22: return 20;
                case 0x09: return 21;
                default:
                    if (vk >= 0x30 && vk <= 0x39) return (int)vk - 0x30 + 7;
                    return -1;
            }
        }
    }
}
