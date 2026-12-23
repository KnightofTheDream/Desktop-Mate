import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm';
import {
  createVRMAnimationClip,
  VRMAnimationLoaderPlugin,
  VRMLookAtQuaternionProxy
} from '@pixiv/three-vrm-animation';

function base64ToArrayBuffer(base64) {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index);
  }
  return bytes.buffer;
}

async function main() {
  const status = document.getElementById('status');
  const renderer = new THREE.WebGLRenderer({ antialias: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
  renderer.setSize(window.innerWidth, window.innerHeight);
  document.body.appendChild(renderer.domElement);

  const scene = new THREE.Scene();
  scene.background = new THREE.Color(0x20242c);
  const camera = new THREE.PerspectiveCamera(
    35,
    window.innerWidth / window.innerHeight,
    0.05,
    100
  );
  const controls = new OrbitControls(camera, renderer.domElement);
  controls.enableDamping = true;

  scene.add(new THREE.HemisphereLight(0xffffff, 0x444444, 2.0));
  const light = new THREE.DirectionalLight(0xffffff, 2.0);
  light.position.set(1.0, 2.0, 2.0);
  scene.add(light);

  const loader = new GLTFLoader();
  loader.register((parser) => new VRMLoaderPlugin(parser));
  loader.register((parser) => new VRMAnimationLoaderPlugin(parser));

  status.textContent = 'Cargando model1.2.vrm…';
  const gltfVrm = await loader.loadAsync('model1.2.vrm');
  const vrm = gltfVrm.userData.vrm;
  if (!vrm) {
    throw new Error('El archivo no contiene un modelo VRM válido');
  }
  VRMUtils.rotateVRM0(vrm);
  vrm.scene.traverse((object) => {
    object.frustumCulled = false;
  });
  scene.add(vrm.scene);

  if (vrm.lookAt) {
    const lookAtProxy = new VRMLookAtQuaternionProxy(vrm.lookAt);
    lookAtProxy.name = 'lookAtQuaternionProxy';
    vrm.scene.add(lookAtProxy);
  }

  const bounds = new THREE.Box3().setFromObject(vrm.scene);
  const size = bounds.getSize(new THREE.Vector3());
  const center = bounds.getCenter(new THREE.Vector3());
  const largest = Math.max(size.x, size.y, size.z);
  const distance = largest / (2 * Math.tan(THREE.MathUtils.degToRad(camera.fov / 2))) * 1.5;
  camera.position.set(center.x, center.y + size.y * 0.1, center.z + distance);
  controls.target.copy(center);
  controls.update();

  let mixer = null;
  const base64 = window.VrmaBridge ? window.VrmaBridge.getVrmaBase64() : '';
  if (base64) {
    status.textContent = 'Cargando animación…';
    const gltfVrma = await loader.parseAsync(base64ToArrayBuffer(base64), '');
    const vrmAnimation = gltfVrma.userData.vrmAnimations?.[0];
    if (vrmAnimation) {
      const clip = createVRMAnimationClip(vrmAnimation, vrm);
      mixer = new THREE.AnimationMixer(vrm.scene);
      mixer.clipAction(clip).play();
      status.textContent = 'Reproduciendo animación';
    } else {
      status.textContent = 'El archivo no contiene una animación VRM válida';
    }
  } else {
    status.textContent = 'Modelo cargado sin animación';
  }

  const timer = new THREE.Timer();
  function animate() {
    requestAnimationFrame(animate);
    timer.update();
    const delta = timer.getDelta();
    if (mixer) {
      mixer.update(delta);
    }
    vrm.update(delta);
    controls.update();
    renderer.render(scene, camera);
  }
  animate();

  window.addEventListener('resize', () => {
    camera.aspect = window.innerWidth / window.innerHeight;
    camera.updateProjectionMatrix();
    renderer.setSize(window.innerWidth, window.innerHeight);
  });
}

main().catch((error) => {
  const status = document.getElementById('status');
  status.textContent = `Error: ${error.message}`;
  console.error(error);
});
