import { EndScreenModule } from './endscreen-module/EndScreenModule.js';
import { CowModule, api } from './CowModule.js';

// The SDK owns playback and the end screen. CowModule renders the current state.
export const gameName = 'Code of Warships';
// Explicit SDK Drawer defaults. Recorded demos are loaded separately by the SDK.
export const stepByStepAnimateSpeed = null;
export const overlayAlpha = 0.2;
export const defaultOverSampling = 2;
// Drawer.renderDefaultScene checks for undefined before accessing the demo sprite.
export const demo = undefined;

export const modules = [
	CowModule,
	EndScreenModule
];

export const playerColors = [
	'#47e2a4', // player 0 starts in the southern half
	'#fd4d2a'  // player 1 starts in the northern half
];

// Fog-of-war toggle in the viewer's settings menu (league 3 and up): everything, or what one player knows.
export const options = [
	{
		title: 'VISION',
		get: function () {
			return api.options.vision;
		},
		set: function (value) {
			api.options.vision = Number(value);
		},
		values: {
			ALL: -1,
			'PLAYER 1': 0,
			'PLAYER 2': 1
		}
	},
	{
		title: 'ZOOM',
		get: function () { return api.options.zoom; },
		set: function (value) { api.options.zoom = Number(value); },
		values: { '1×': 1, '2×': 2, '4×': 4, '8×': 8 }
	}
];
