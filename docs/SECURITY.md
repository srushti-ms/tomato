# Security review status

Tomato uses its existing authentication and ownership mechanisms. Security-sensitive implementation and authorization documentation have not been independently audited in this run.

An independent review is required before production deployment. Its scope should include identity and role isolation, payment event verification, sensitive data handling and deployment configuration. No security certification is claimed here.

The evaluator actor-creation endpoint is not implemented. The EVALUATION_API_ENABLED setting alone does not activate such an endpoint. Do not treat the flag as evidence of a working evaluator deployment.