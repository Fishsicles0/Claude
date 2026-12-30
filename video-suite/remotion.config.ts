import {Config} from '@remotion/cli/config';
import {enableTailwind} from '@remotion/tailwind-v4';

Config.setVideoImageFormat('png'); // lossless frames: small UI text stays sharp
Config.setOverwriteOutput(true);
Config.overrideWebpackConfig((c) => enableTailwind(c));
