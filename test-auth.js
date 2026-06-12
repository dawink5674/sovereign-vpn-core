const crypto = require('crypto');
const apiKey = process.env.API_KEY || 'secret';
const clientKey = 'secret';

const apiKeyBuffer = Buffer.from(apiKey);
const clientKeyBuffer = Buffer.from(clientKey);

if (apiKeyBuffer.length !== clientKeyBuffer.length || !crypto.timingSafeEqual(apiKeyBuffer, clientKeyBuffer)) {
  console.log('Unauthorized');
} else {
  console.log('Authorized');
}
