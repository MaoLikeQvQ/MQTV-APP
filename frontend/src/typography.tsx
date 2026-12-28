import React from 'react';
import type {ComponentProps} from 'react';
import {StyleSheet, Text as NativeText} from 'react-native';

// Registered by the Android host before it starts the React surface.
export const appFontFamily = 'QYWenKai';

const styles = StyleSheet.create({
  text: {fontFamily: appFontFamily},
});

export function Text({style, ...props}: ComponentProps<typeof NativeText>) {
  return <NativeText {...props} style={[styles.text, style]}/>;
}
