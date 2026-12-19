output "event_archive_bucket" {
  description = "S3 bucket for archived raw events"
  value       = aws_s3_bucket.event_archive.bucket
}

output "graph_snapshots_bucket" {
  description = "S3 bucket for point-in-time Graph Builder snapshots"
  value       = aws_s3_bucket.graph_snapshots.bucket
}

output "rds_endpoint" {
  description = "RDS PostgreSQL endpoint"
  value       = aws_db_instance.postgres.endpoint
}

output "ecs_cluster_name" {
  description = "ECS Fargate cluster name"
  value       = aws_ecs_cluster.ringwatch.name
}

