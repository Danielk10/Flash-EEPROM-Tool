#!/bin/sh
# CH347T, I2C, Android ARM. Ejecutar desde el clon completo.
exec bash "$(dirname "$0")/tools/eeprom24/build.sh" ch347eeprom
