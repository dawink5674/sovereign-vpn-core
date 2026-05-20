#!/bin/bash
cd control-plane-api
npm install
kill $(lsof -t -i :8080) 2>/dev/null || true
node index.js > output.log 2>&1 &
SERVER_PID=$!
sleep 2

MALICIOUS_KEY="G1ReQCSgRG/MdfF5/SMrcnU+lKQMlwkr9aIA7/ZK5WI=\`echo bad\`"
echo "Registering..."
curl -s -X POST http://localhost:8080/api/peers \
  -H "Content-Type: application/json" \
  -d "{\"name\": \"test\", \"publicKey\": \"$MALICIOUS_KEY\"}"

echo -e "\nRevoking..."
curl -s -X DELETE "http://localhost:8080/api/peers/$(node -e "console.log(encodeURIComponent('$MALICIOUS_KEY'))")"

echo -e "\nServer Logs:"
cat output.log

kill $SERVER_PID
