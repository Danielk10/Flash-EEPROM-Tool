#!/bin/sh
# FT232H, I2C, Android ARM. Ejecutar desde el clon completo.
exec bash "$(dirname "$0")/tools/eeprom24/build.sh" ft232heeprom
