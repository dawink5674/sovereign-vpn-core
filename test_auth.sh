#!/bin/bash
curl -s http://localhost:8080/api/peers
echo
curl -X POST -H "Content-Type: application/json" -d '{"name": "test", "publicKey": "aG93ZGllZGRkZGRkZGRkZGRkZGRkZGRkZGRkZGRkZA=="}' http://localhost:8080/api/peers
echo
curl -X DELETE http://localhost:8080/api/peers/aG93ZGllZGRkZGRkZGRkZGRkZGRkZGRkZGRkZGRkZA%3D%3D
echo
