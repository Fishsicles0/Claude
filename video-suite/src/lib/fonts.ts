import {loadFont} from '@remotion/fonts';
import {staticFile} from 'remotion';

loadFont({family: 'Inter', url: staticFile('fonts/font-inter-latin.woff2'), weight: '100 900'});
loadFont({family: 'JetBrains Mono', url: staticFile('fonts/font-jetbrains-mono-latin.woff2'), weight: '400 800'});
