// Listen Together v1: pintu masuk Worker `musicverse-together` (Worker BARU, terpisah dari musicverse-b2-backup).
export { Room } from './room.js';
export { PublicRoomDirectory } from './directory.js';
export { PublicChat } from './public-chat.js';
import { handleRequest } from './router.js';

export default {
  fetch(request, env) {
    return handleRequest(request, env);
  },
};
